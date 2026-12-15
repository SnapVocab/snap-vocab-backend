package vn.ptit.snapvocab.notification.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Metrics;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.ptit.snapvocab.audit.domain.dto.AuditTarget;
import vn.ptit.snapvocab.audit.domain.enumeration.AuditAction;
import vn.ptit.snapvocab.audit.domain.enumeration.AuditTargetType;
import vn.ptit.snapvocab.audit.service.AdminAuditService;
import vn.ptit.snapvocab.audit.service.AuditDiff;
import vn.ptit.snapvocab.notification.domain.Notification;
import vn.ptit.snapvocab.notification.domain.UserNotification;
import vn.ptit.snapvocab.notification.domain.dto.AdminNotificationItemDTO;
import vn.ptit.snapvocab.notification.domain.dto.AdminNotificationPageDTO;
import vn.ptit.snapvocab.notification.domain.dto.AdminNotificationSummaryDTO;
import vn.ptit.snapvocab.notification.domain.dto.AudienceCountDTO;
import vn.ptit.snapvocab.notification.domain.dto.NotificationPageDTO;
import vn.ptit.snapvocab.notification.domain.dto.NotificationReadDTO;
import vn.ptit.snapvocab.notification.domain.dto.NotificationRouteDTO;
import vn.ptit.snapvocab.notification.domain.dto.NotificationRevokeRequest;
import vn.ptit.snapvocab.notification.domain.dto.NotificationRevokeResultDTO;
import vn.ptit.snapvocab.notification.domain.dto.ReadAllResultDTO;
import vn.ptit.snapvocab.notification.domain.dto.SystemNotificationRequest;
import vn.ptit.snapvocab.notification.domain.dto.SystemNotificationResultDTO;
import vn.ptit.snapvocab.notification.domain.dto.UnreadCountDTO;
import vn.ptit.snapvocab.notification.domain.enumeration.NotificationErrorCode;
import vn.ptit.snapvocab.notification.domain.enumeration.NotificationType;
import vn.ptit.snapvocab.notification.exception.NotificationException;
import vn.ptit.snapvocab.notification.repository.NotificationRepository;
import vn.ptit.snapvocab.notification.repository.UserNotificationRepository;
import vn.ptit.snapvocab.notification.repository.UserNotificationRepository.NotificationReadCount;
import vn.ptit.snapvocab.user.repository.UserRepository;

/** Quản lý hộp thông báo của người học và thông báo hệ thống do admin tạo. */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

	/** Client kiểm tra lại đích điều hướng bằng danh sách của app và bỏ qua route lạ. */
	public static final Set<String> ROUTES = Set.of("/study/select", "/missions", "/shop", "/stats", "/settings",
			"/level-progress");

	private static final List<NotificationRouteDTO> ROUTE_DEFINITIONS = List.of(
			new NotificationRouteDTO("/study/select", "Phiên ôn tập hôm nay", "Chuyển thẳng đến phiên ôn tập thẻ hôm nay"),
			new NotificationRouteDTO("/missions", "Nhiệm vụ hằng ngày", "Mở màn hình danh sách nhiệm vụ và rương thưởng"),
			new NotificationRouteDTO("/shop", "Cửa hàng & Vật phẩm", "Mở màn hình mua sắm và trang bị vật phẩm"),
			new NotificationRouteDTO("/stats", "Thống kê học tập", "Mở màn hình thống kê tiến độ học tập và streak"),
			new NotificationRouteDTO("/settings", "Cài đặt ứng dụng", "Mở màn hình cấu hình giờ nhắc và tài khoản"),
			new NotificationRouteDTO("/level-progress", "Cấp độ", "Mở màn hình cấp độ và lộ trình phần thưởng")
	);

	private static final int DEFAULT_PAGE_SIZE = 20;
	private static final int MAX_PAGE_SIZE = 50;

	private static final List<String> NOTIFICATION_AUDIT_FIELDS = List.of("title", "content", "route", "recipientCount");

	private final NotificationRepository notificationRepository;
	private final UserNotificationRepository userNotificationRepository;
	private final UserRepository userRepository;
	private final AdminAuditService audit;
	private final ObjectMapper objectMapper;

	/** Gom nội dung admin đã gửi để ghi audit. */
	private record NotificationAudit(String title, String content, String route, Integer recipientCount) {
	}

	/** Giới hạn size từ 1 đến 50 bằng cách kéo giá trị về biên hợp lệ. */
	@Transactional(readOnly = true)
	public NotificationPageDTO list(Long userId, Long cursor, Integer size) {
		int limit = size == null ? DEFAULT_PAGE_SIZE : Math.max(1, Math.min(size, MAX_PAGE_SIZE));
		List<UserNotification> rows = userNotificationRepository.findByUserIdAndIdLessThanOrderByIdDesc(userId,
				cursor == null ? Long.MAX_VALUE : cursor, Limit.of(limit));
		Long nextCursor = rows.size() == limit ? rows.get(rows.size() - 1).getId() : null;
		return new NotificationPageDTO(rows.stream().map(NotificationService::toItem).toList(), nextCursor);
	}

	/** Đếm thông báo chưa đọc của user để hiển thị số trên biểu tượng hộp thư. */
	@Transactional(readOnly = true)
	public UnreadCountDTO unreadCount(Long userId) {
		return new UnreadCountDTO(userNotificationRepository.countByUserIdAndIsReadFalse(userId));
	}

	/** Đánh dấu đã đọc một lần. Request gửi lại giữ nguyên readAt ban đầu. */
	@Transactional
	public NotificationReadDTO markRead(Long userId, Long id) {
		UserNotification row = userNotificationRepository.findByIdAndUserId(id, userId)
				.orElseThrow(() -> new NotificationException(NotificationErrorCode.NOTIFICATION_NOT_FOUND,
						"Notification " + id + " not found"));
		if (!Boolean.TRUE.equals(row.getIsRead())) {
			row.setIsRead(true);
			row.setReadAt(now());
		}
		return new NotificationReadDTO(row.getId(), true, row.getReadAt());
	}

	/** Đánh dấu tất cả thông báo chưa đọc của user trong một lần. */
	@Transactional
	public ReadAllResultDTO markAllRead(Long userId) {
		return new ReadAllResultDTO(userNotificationRepository.markAllRead(userId, now()));
	}

	/** Lưu thông báo rồi tạo một dòng inbox cho mỗi user đang kích hoạt trong cùng transaction. Luồng SYSTEM này không gửi push. */
	@Transactional
	public SystemNotificationResultDTO createSystem(SystemNotificationRequest request) {
		if (request.route() != null && !ROUTES.contains(request.route())) {
			throw new NotificationException(NotificationErrorCode.ROUTE_NOT_ALLOWED, "Route not allowed: " + request.route());
		}
		Notification saved;
		try {
			saved = notificationRepository.saveAndFlush(Notification.builder()
					.type(NotificationType.SYSTEM)
					.title(request.title())
					.content(request.content())
					.route(request.route())
					.dedupeKey(Notification.systemDedupeKey(request.dedupeKey()))
					.recipientCount(0)
					.build());
		} catch (DataIntegrityViolationException e) {
			Metrics.counter("notification.deduped", "type", NotificationType.SYSTEM.name()).increment();
			throw new NotificationException(NotificationErrorCode.DUPLICATE_NOTIFICATION,
					"dedupeKey already used: " + request.dedupeKey());
		}
		int recipients = userNotificationRepository.fanOut(saved.getId());
		saved.setRecipientCount(recipients);
		notificationRepository.save(saved);

		audit.record(AuditAction.SYSTEM_NOTIFICATION_SENT,
				AuditTarget.of(AuditTargetType.NOTIFICATION, saved.getId(), saved.getTitle(), request.dedupeKey()),
				AuditDiff.of(objectMapper, null, new NotificationAudit(saved.getTitle(), saved.getContent(),
						saved.getRoute(), recipients), NOTIFICATION_AUDIT_FIELDS), null, null, null);
		Metrics.counter("notification.created", "type", NotificationType.SYSTEM.name()).increment();
		log.info("SYSTEM notification {} ({}) delivered to {} users", saved.getId(), saved.getDedupeKey(), recipients);
		return new SystemNotificationResultDTO(saved.getId(), recipients);
	}

	// Các thao tác thông báo bên quản trị.

	/** Lọc và phân trang các thông báo trong trang quản trị, kèm số liệu tóm tắt. */
	@Transactional(readOnly = true)
	public AdminNotificationPageDTO listAdmin(int page, int size, String typeStr, String status, String q) {
		NotificationType type = null;
		if (typeStr != null && !typeStr.isBlank() && !"ALL".equalsIgnoreCase(typeStr)) {
			try {
				type = NotificationType.valueOf(typeStr.toUpperCase());
			} catch (IllegalArgumentException ignored) {
				// Kiểu không nhận diện được dùng bộ lọc mặc định lấy mọi kiểu.
			}
		}

		Boolean isRevoked = null;
		if ("REVOKED".equalsIgnoreCase(status)) {
			isRevoked = true;
		} else if ("SENT".equalsIgnoreCase(status) || "ACTIVE".equalsIgnoreCase(status)) {
			isRevoked = false;
		}

		String searchPattern = (q != null && !q.isBlank()) ? "%" + q.trim().toLowerCase() + "%" : null;
		int pageSize = Math.max(1, Math.min(size, 100));
		int pageNum = Math.max(0, page);

		Page<Notification> pageResult = notificationRepository.searchAdmin(type, isRevoked, searchPattern,
				PageRequest.of(pageNum, pageSize));

		List<Notification> list = pageResult.getContent();
		Map<Long, Long> readMap;
		if (!list.isEmpty()) {
			List<Long> ids = list.stream().map(Notification::getId).toList();
			List<NotificationReadCount> readCounts = userNotificationRepository.countReadByNotificationIds(ids);
			readMap = readCounts.stream().collect(Collectors.toMap(NotificationReadCount::getNotificationId,
					NotificationReadCount::getReadCount));
		} else {
			readMap = Map.of();
		}

		List<AdminNotificationItemDTO> items = list.stream().map(n -> {
			long read = readMap.getOrDefault(n.getId(), 0L);
			long recipients = n.getRecipientCount();
			long unread = Math.max(0, recipients - read);
			String itemStatus = n.isRevoked() ? "REVOKED" : "SENT";
			return new AdminNotificationItemDTO(
					n.getId(),
					n.getTitle(),
					n.getContent(),
					n.getType(),
					n.getRoute(),
					n.getDedupeKey(),
					n.getCreatedAt(),
					n.getRevokedAt(),
					n.getRevokedBy(),
					n.getRecallReason(),
					itemStatus,
					recipients,
					read,
					unread
			);
		}).toList();

		// Admin messages only, over all of them: reminders are one row per learner per day and would swamp the counts,
		// and a page's rows are not the whole picture.
		long activeCount = notificationRepository.countByTypeAndRevokedAtIsNull(NotificationType.SYSTEM);
		long revokedCount = notificationRepository.countByTypeAndRevokedAtIsNotNull(NotificationType.SYSTEM);
		long totalSent = activeCount + revokedCount;
		long totalRecipients = notificationRepository.sumActiveRecipients(NotificationType.SYSTEM);
		long totalRead = userNotificationRepository.countReadOfActive(NotificationType.SYSTEM);
		double readRate = totalRecipients > 0 ? Math.round(((double) totalRead / totalRecipients) * 1000.0) / 10.0 : 0.0;

		AdminNotificationSummaryDTO summary = new AdminNotificationSummaryDTO(
				totalSent,
				activeCount,
				revokedCount,
				totalRecipients,
				totalRead,
				readRate
		);

		return new AdminNotificationPageDTO(
				items,
				pageResult.getTotalElements(),
				pageResult.getTotalPages(),
				pageNum,
				pageSize,
				summary
		);
	}

	/** Đọc chi tiết một thông báo theo ID cho trang quản trị. */
	@Transactional(readOnly = true)
	public AdminNotificationItemDTO getAdminNotification(Long id) {
		Notification n = notificationRepository.findById(id)
				.orElseThrow(() -> new NotificationException(NotificationErrorCode.NOTIFICATION_NOT_FOUND,
						"Notification " + id + " not found"));
		long read = userNotificationRepository.countByNotificationIdAndIsReadTrue(id);
		long recipients = n.getRecipientCount();
		long unread = Math.max(0, recipients - read);
		String status = n.isRevoked() ? "REVOKED" : "SENT";
		return new AdminNotificationItemDTO(
				n.getId(),
				n.getTitle(),
				n.getContent(),
				n.getType(),
				n.getRoute(),
				n.getDedupeKey(),
				n.getCreatedAt(),
				n.getRevokedAt(),
				n.getRevokedBy(),
				n.getRecallReason(),
				status,
				recipients,
				read,
				unread
		);
	}

	/** Đếm số tài khoản đang kích hoạt sẽ nhận thông báo hệ thống. */
	@Transactional(readOnly = true)
	public AudienceCountDTO getAudienceCount() {
		return new AudienceCountDTO(userRepository.countByActivatedTrue());
	}

	/** Trả các đích điều hướng mà admin có thể chọn cho thông báo. */
	@Transactional(readOnly = true)
	public List<NotificationRouteDTO> getRoutes() {
		return ROUTE_DEFINITIONS;
	}

	/** Thu hồi thông báo qua thao tác quản trị và lưu lý do trong audit. */
	@Transactional
	public NotificationRevokeResultDTO revokeNotification(Long id, NotificationRevokeRequest request, String adminEmail) {
		Notification notification = notificationRepository.findById(id)
				.orElseThrow(() -> new NotificationException(NotificationErrorCode.NOTIFICATION_NOT_FOUND,
						"Notification " + id + " not found"));

		if (notification.isRevoked()) {
			throw new NotificationException(NotificationErrorCode.NOTIFICATION_ALREADY_REVOKED,
					"Notification " + id + " is already revoked");
		}
		if (notification.getType() != NotificationType.SYSTEM) {
			throw new NotificationException(NotificationErrorCode.CANNOT_REVOKE_NOTIFICATION_TYPE,
					"Only SYSTEM notifications can be revoked");
		}
		if (request.reason() == null || request.reason().trim().length() < 3) {
			throw new NotificationException(NotificationErrorCode.INVALID_RECALL_REASON,
					"Recall reason must be at least 3 characters");
		}

		Instant when = now();
		String actor = (adminEmail != null && !adminEmail.isBlank()) ? adminEmail : "admin@snapvocab.com";
		notification.revoke(actor, request.reason().trim(), when);
		notificationRepository.save(notification);

		int removedInboxCount = userNotificationRepository.deleteByNotificationId(id);

		audit.record(
				AuditAction.SYSTEM_NOTIFICATION_REVOKED,
				AuditTarget.of(AuditTargetType.NOTIFICATION, notification.getId(), notification.getTitle(), notification.getDedupeKey()),
				AuditDiff.of(objectMapper,
						new NotificationAudit(notification.getTitle(), notification.getContent(), notification.getRoute(), notification.getRecipientCount()),
						new NotificationAudit(notification.getTitle(), notification.getContent(), notification.getRoute(), 0),
						NOTIFICATION_AUDIT_FIELDS),
				request.reason().trim(),
				null,
				null
		);

		log.info("Notification {} ({}) revoked by {}: removed {} inbox entries", id, notification.getDedupeKey(), actor, removedInboxCount);
		return new NotificationRevokeResultDTO(id, "REVOKED", when, actor, request.reason().trim(), removedInboxCount);
	}

	private static NotificationPageDTO.Item toItem(UserNotification row) {
		Notification n = row.getNotification();
		return new NotificationPageDTO.Item(row.getId(), n.getType(), n.getTitle(), n.getContent(), n.getRoute(),
				row.getIsRead(), row.getReadAt(), n.getCreatedAt());
	}

	/** Giữ thời gian ở độ chính xác DATETIME(6) để lượt đánh dấu lại trả đúng readAt đã lưu. */
	static Instant now() {
		return Instant.now().truncatedTo(ChronoUnit.MICROS);
	}
}
