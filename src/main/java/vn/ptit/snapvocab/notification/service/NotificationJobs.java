package vn.ptit.snapvocab.notification.service;

import io.micrometer.core.instrument.Metrics;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.ptit.snapvocab.notification.domain.Notification;
import vn.ptit.snapvocab.notification.domain.UserNotification;
import vn.ptit.snapvocab.notification.domain.enumeration.NotificationType;
import vn.ptit.snapvocab.notification.repository.DeviceTokenRepository;
import vn.ptit.snapvocab.notification.repository.NotificationRepository;
import vn.ptit.snapvocab.notification.repository.NotificationRepository.SrsReminderCandidate;
import vn.ptit.snapvocab.notification.repository.NotificationRepository.StreakWarningCandidate;
import vn.ptit.snapvocab.notification.repository.UserNotificationRepository;
import vn.ptit.snapvocab.progress.service.ProgressService;
import vn.ptit.snapvocab.progress.service.StreakFreezeService;
import vn.ptit.snapvocab.study.service.CollectionStudyPlanner;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.vocab.domain.enumeration.CardState;
import vn.ptit.snapvocab.vocab.repository.FsrsRecordRepository;

/**
 * Chạy các tác vụ nhắc ôn, cảnh báo streak và dọn dữ liệu cũ.
 * Khóa duy nhất dedupe_key giúp nhiều instance có thể chạy cùng lịch, chỉ instance tạo được dòng mới gửi push.
 */
@Slf4j
@Component
public class NotificationJobs {

	/** Thông báo nhắc ôn mở phiên học hôm nay. */
	static final String SRS_ROUTE = "/study/select";
	static final int WINDOW_MINUTES = 30;
	static final int RETENTION_DAYS = 90;
	/** Thông báo nhắc chỉ có ích trong ngày. Thông báo hệ thống dùng thời gian lưu dài hơn. */
	static final int REMINDER_RETENTION_DAYS = 7;
	static final List<String> REMINDER_TYPES = List.of(NotificationType.SRS_REMINDER.name(),
			NotificationType.STREAK_WARNING.name());
	static final List<String> ALL_TYPES = Arrays.stream(NotificationType.values()).map(Enum::name).toList();
	/** Chỉ cảnh báo nếu streak đạt số ngày tối thiểu. */
	static final int STREAK_WARNING_MIN = 3;
	static final int TOKEN_IDLE_DAYS = 60;
	static final int DELETE_BATCH = 5000;

	private final NotificationRepository notificationRepository;
	private final UserNotificationRepository userNotificationRepository;
	private final DeviceTokenRepository deviceTokenRepository;
	private final FsrsRecordRepository fsrsRecordRepository;
	private final UserRepository userRepository;
	private final StreakFreezeService streakFreezeService;
	private final PushSender pushSender;
	private final TransactionTemplate transaction;
	private final boolean srsReminderEnabled;
	private final boolean streakWarningEnabled;

	public NotificationJobs(NotificationRepository notificationRepository,
			UserNotificationRepository userNotificationRepository, DeviceTokenRepository deviceTokenRepository,
			FsrsRecordRepository fsrsRecordRepository, UserRepository userRepository,
			StreakFreezeService streakFreezeService, PushSender pushSender, PlatformTransactionManager transactionManager,
			// Bật job nhắc ôn theo cấu hình từng môi trường.
			@Value("${notification.srs-reminder.enabled:false}") boolean srsReminderEnabled,
			// Bật job cảnh báo streak ở môi trường đã hỗ trợ loại thông báo này.
			@Value("${notification.streak-warning.enabled:false}") boolean streakWarningEnabled) {
		this.notificationRepository = notificationRepository;
		this.userNotificationRepository = userNotificationRepository;
		this.deviceTokenRepository = deviceTokenRepository;
		this.fsrsRecordRepository = fsrsRecordRepository;
		this.userRepository = userRepository;
		this.streakFreezeService = streakFreezeService;
		this.pushSender = pushSender;
		this.transaction = new TransactionTemplate(transactionManager);
		this.srsReminderEnabled = srsReminderEnabled;
		this.streakWarningEnabled = streakWarningEnabled;
	}

	@Scheduled(cron = "0 */5 * * * *", zone = "Asia/Ho_Chi_Minh")
	public void srsReminderTick() {
		if (srsReminderEnabled) {
			runSrsReminders(Instant.now());
		}
	}

	/** Chạy từ 21:00 giờ Việt Nam và lặp mỗi năm phút đến 21:55 để có thể chạy bù sau restart. */
	@Scheduled(cron = "0 */5 21 * * *", zone = "Asia/Ho_Chi_Minh")
	public void streakWarningTick() {
		if (streakWarningEnabled) {
			runStreakWarnings(Instant.now());
		}
	}

	@Scheduled(cron = "0 0 3 * * SUN", zone = "Asia/Ho_Chi_Minh")
	public void retentionTick() {
		purge(Instant.now());
	}

	/**
	 * Chọn user có giờ nhắc đến trong 30 phút gần đây, còn thẻ đến hạn và chưa có nhắc hôm nay.
	 * Trả số nhắc mới, một user gặp lỗi không ngăn phần còn lại.
	 */
	public int runSrsReminders(Instant now) {
		LocalDateTime nowVn = LocalDateTime.ofInstant(now, ProgressService.ZONE);
		LocalTime end = nowVn.toLocalTime().truncatedTo(ChronoUnit.SECONDS);
		LocalTime start = end.minusMinutes(WINDOW_MINUTES);
		if (start.isAfter(end)) {
			start = LocalTime.MIDNIGHT; // Giới hạn cửa sổ tìm kiếm trong cùng ngày, không lùi qua nửa đêm.
		}
		LocalDate today = nowVn.toLocalDate();
		LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC); // Đọc mốc đến hạn FSRS theo UTC.
		LocalDateTime dayStartUtc = today.atStartOfDay(ProgressService.ZONE).withZoneSameInstant(ZoneOffset.UTC)
				.toLocalDateTime();
		LocalDateTime dayEndUtc = today.plusDays(1).atStartOfDay(ProgressService.ZONE)
				.withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
		int created = 0;
		for (SrsReminderCandidate c : notificationRepository.findSrsReminderCandidates(start, end, today)) {
			try {
				long due = fsrsRecordRepository.countDueToday(c.getUserId(), CardState.SUSPENDED,
						CollectionStudyPlanner.LEARNING_STATES, nowUtc, dayStartUtc, dayEndUtc);
				if (due == 0) {
					continue; // Chưa có thẻ đến hạn thì bỏ qua. Lượt chạy sau trong cùng cửa sổ sẽ kiểm tra lại.
				}
				SrsReminderTemplate.Rendered copy = SrsReminderTemplate.render(c.getUiLanguage(), c.getFirstName(), due);
				UserNotification saved = createReminder(c.getUserId(), NotificationType.SRS_REMINDER, copy,
						Notification.srsReminderDedupeKey(c.getUserId(), today), now);
				if (saved == null) {
					continue;
				}
				created++;
				if (c.isPushEnabled()) {
					push(c.getUserId(), saved);
				}
			} catch (RuntimeException e) {
				log.error("SRS reminder failed for user {}", c.getUserId(), e);
			}
		}
		return created;
	}

	/**
	 * Tìm user có chuỗi ít nhất ba ngày và chưa học hôm nay. Nội dung cảnh báo phân biệt còn lượt giữ hay sắp đứt chuỗi.
	 * Trả số cảnh báo mới và xử lý độc lập từng người học.
	 */
	public int runStreakWarnings(Instant now) {
		LocalDate today = LocalDate.ofInstant(now, ProgressService.ZONE);
		int created = 0;
		for (StreakWarningCandidate c : notificationRepository.findStreakWarningCandidates(STREAK_WARNING_MIN, today)) {
			try {
				User user = userRepository.findById(c.getUserId()).orElse(null);
				if (user == null || user.getLastStudiedAt() == null
						|| !LocalDate.ofInstant(user.getLastStudiedAt(), ProgressService.ZONE).isBefore(today)) {
					continue; // User đã học hôm nay nên không cần cảnh báo.
				}
				StreakFreezeService.Settlement s = streakFreezeService.preview(user, today);
				int streak = s.streak(user.getStreakDays(), today);
				if (streak < STREAK_WARNING_MIN) {
					continue; // Chuỗi đã đứt khi tính lại theo thời gian hiện tại.
				}
				SrsReminderTemplate.Rendered copy = StreakWarningTemplate.render(c.getUiLanguage(), streak,
						s.remaining() > 0);
				UserNotification saved = createReminder(c.getUserId(), NotificationType.STREAK_WARNING, copy,
						Notification.streakWarningDedupeKey(c.getUserId(), today), now);
				if (saved == null) {
					continue;
				}
				created++;
				if (!Boolean.FALSE.equals(c.getPushEnabled())) {
					push(c.getUserId(), saved);
				}
			} catch (RuntimeException e) {
				log.error("Streak warning failed for user {}", c.getUserId(), e);
			}
		}
		return created;
	}

	/**
	 * Tạo thông báo trong transaction riêng. Trả null khi lượt khác đã ghi cùng khóa ngày.
	 * Nhắc cũ chỉ bị thay thế nếu thông báo mới commit thành công.
	 */
	private UserNotification createReminder(Long userId, NotificationType type, SrsReminderTemplate.Rendered copy,
			String dedupeKey, Instant now) {
		try {
			UserNotification saved = transaction.execute(s -> {
				Notification n = notificationRepository.saveAndFlush(Notification.builder()
						.type(type)
						.title(copy.title())
						.content(copy.body())
						.route(SRS_ROUTE)
						.dedupeKey(dedupeKey)
						.build());
				userNotificationRepository.markUnreadOfTypeRead(userId, type, now);
				return userNotificationRepository.save(UserNotification.builder()
						.user(userRepository.getReferenceById(userId))
						.notification(n)
						.build());
			});
			Metrics.counter("notification.created", "type", type.name()).increment();
			return saved;
		} catch (DataIntegrityViolationException e) {
			Metrics.counter("notification.deduped", "type", type.name()).increment();
			return null;
		}
	}

	/**
	 * Gửi push sau commit đến thiết bị của user. Lỗi push vẫn giữ nội dung trong app.
	 * badge là con số chưa đọc hiện trên biểu tượng iOS.
	 */
	private void push(Long userId, UserNotification saved) {
		Notification n = saved.getNotification();
		Map<String, Object> data = Map.of("userNotificationId", saved.getId(), "userId", userId,
				"type", n.getType().name(), "route", n.getRoute());
		int unread = (int) userNotificationRepository.countByUserIdAndIsReadFalse(userId);
		List<PushSender.PushMessage> messages = new ArrayList<>();
		for (String token : deviceTokenRepository.findTokensByUserId(userId)) {
			messages.add(new PushSender.PushMessage(token, n.getTitle(), n.getContent(), data, unread));
		}
		pushSender.send(messages);
	}

	/**
	 * Dọn nhắc ôn quá bảy ngày, thông báo khác quá 90 ngày và các dòng hộp thư liên quan theo lô 5000.
	 * Sau đó dọn token thiết bị không được gặp trong 60 ngày.
	 */
	public void purge(Instant now) {
		long inbox = 0;
		long messages = 0;
		for (Map.Entry<List<String>, Integer> rule : Map.of(REMINDER_TYPES, REMINDER_RETENTION_DAYS, ALL_TYPES,
				RETENTION_DAYS).entrySet()) {
			Instant cutoff = now.minus(rule.getValue(), ChronoUnit.DAYS);
			inbox += drain(() -> userNotificationRepository.deleteOfNotificationsCreatedBefore(rule.getKey(), cutoff,
					DELETE_BATCH));
			messages += drain(() -> notificationRepository.deleteCreatedBefore(rule.getKey(), cutoff, DELETE_BATCH));
		}
		Integer tokens = transaction.execute(s -> deviceTokenRepository.deleteNotSeenSince(now.minus(TOKEN_IDLE_DAYS,
				ChronoUnit.DAYS)));
		if (tokens != null && tokens > 0) {
			Metrics.counter("device_token.removed", "reason", "expired").increment(tokens);
		}
		log.info("Notification retention: {} inbox rows, {} notifications, {} device tokens removed", inbox, messages, tokens);
	}

	private long drain(IntSupplier batch) {
		long total = 0;
		int deleted;
		do {
			deleted = transaction.execute(s -> batch.getAsInt());
			total += deleted;
		} while (deleted == DELETE_BATCH);
		return total;
	}
}
