package vn.ptit.snapvocab.mission.service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Metrics;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import vn.ptit.snapvocab.mission.domain.MissionTemplate;
import vn.ptit.snapvocab.mission.domain.UserDailyMission;
import vn.ptit.snapvocab.mission.domain.UserDailyMissionProgressLog;
import vn.ptit.snapvocab.mission.domain.UserWordCredit;
import vn.ptit.snapvocab.mission.domain.enumeration.MissionCategory;
import vn.ptit.snapvocab.mission.domain.enumeration.MissionEligibilityRule;
import vn.ptit.snapvocab.mission.domain.enumeration.MissionTriggerEvent;
import vn.ptit.snapvocab.mission.repository.MissionTemplateRepository;
import vn.ptit.snapvocab.mission.repository.UserDailyMissionProgressLogRepository;
import vn.ptit.snapvocab.mission.repository.UserDailyMissionRepository;
import vn.ptit.snapvocab.mission.repository.UserWordCreditRepository;
import vn.ptit.snapvocab.progress.service.ProgressService;
import vn.ptit.snapvocab.progress.service.StreakFreezeService;
import vn.ptit.snapvocab.shop.domain.UserItem;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemType;
import vn.ptit.snapvocab.shop.repository.BoosterActivationRepository;
import vn.ptit.snapvocab.shop.repository.ShopItemRepository;
import vn.ptit.snapvocab.shop.repository.UserItemRepository;
import vn.ptit.snapvocab.user.service.MailService;
import vn.ptit.snapvocab.shop.service.ShopPurchasePolicy;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.study.service.StudyService;

/**
 * Gán và cập nhật nhiệm vụ ngày. Hai bước đều chạy trong transaction của lớp gọi.
 * Lớp gọi phải giữ khóa bản ghi {@code users} trước để các thay đổi của một user được thực hiện tuần tự.
 */
@Service
@Slf4j
public class MissionTracker {

	/** Dùng chung mốc đổi ngày với module tiến độ. */
	public static final ZoneId ZONE = ProgressService.ZONE;

	/** Danh mục tương ứng với từng vị trí trong bộ nhiệm vụ ngày. */
	static final List<Set<MissionCategory>> SLOTS = List.of(
			EnumSet.of(MissionCategory.SCAN),
			EnumSet.of(MissionCategory.VOCABULARY),
			EnumSet.of(MissionCategory.FLASHCARD, MissionCategory.SRS, MissionCategory.PRONUNCIATION),
			EnumSet.of(MissionCategory.QUIZ),
			EnumSet.of(MissionCategory.RETENTION, MissionCategory.SHOP));

	public static final String POOL_INSUFFICIENT_METRIC = "mission.pool.insufficient";

	/** Danh sách trigger mà phiên bản app đang gọi có thể hiển thị, phân tách bằng dấu phẩy. */
	public static final String TRIGGERS_HEADER = "X-Mission-Triggers";

	public enum Assignment {
		EXISTING, ASSIGNED, POOL_INSUFFICIENT
	}

	private final MissionTemplateRepository templateRepository;
	private final UserDailyMissionRepository missionRepository;
	private final UserDailyMissionProgressLogRepository progressLogRepository;
	private final UserWordCreditRepository wordCreditRepository;
	private final UserRepository userRepository;
	private final UserItemRepository userItemRepository;
	private final ShopItemRepository shopItemRepository;
	private final BoosterActivationRepository activationRepository;
	private final StreakFreezeService streakFreezeService;
	private final ObjectProvider<StudyService> studyService;
	private final Counter poolInsufficient;
	private final ObjectProvider<MailService> mailService;
	private final String alertEmail;
	/** Thời điểm gửi cảnh báo gần nhất tính theo mili giây. Mỗi khoảng ALERT_INTERVAL_MS gửi tối đa một email. */
	private final AtomicLong lastAlertAt = new AtomicLong(Long.MIN_VALUE / 2);
	static final long ALERT_INTERVAL_MS = 60 * 60 * 1000L;

	public MissionTracker(MissionTemplateRepository templateRepository, UserDailyMissionRepository missionRepository,
			UserDailyMissionProgressLogRepository progressLogRepository, UserWordCreditRepository wordCreditRepository,
			UserRepository userRepository, UserItemRepository userItemRepository, ShopItemRepository shopItemRepository,
			BoosterActivationRepository activationRepository, StreakFreezeService streakFreezeService,
			ObjectProvider<StudyService> studyService, ObjectProvider<MeterRegistry> meterRegistry,
			ObjectProvider<MailService> mailService, @Value("${mission.alert-email:}") String alertEmail) {
		this.templateRepository = templateRepository;
		this.missionRepository = missionRepository;
		this.progressLogRepository = progressLogRepository;
		this.wordCreditRepository = wordCreditRepository;
		this.userRepository = userRepository;
		this.userItemRepository = userItemRepository;
		this.shopItemRepository = shopItemRepository;
		this.activationRepository = activationRepository;
		this.streakFreezeService = streakFreezeService;
		// Lấy StudyService theo yêu cầu vì service học cũng phụ thuộc MissionTracker.
		this.studyService = studyService;
		// Tăng bộ đếm mission_pool_insufficient_total khi thiếu mẫu. Bình thường chỉ số này bằng 0.
		this.poolInsufficient = Counter.builder(POOL_INSUFFICIENT_METRIC)
				.description("ensureAssigned results that could not fill 5 slots (catalog misconfigured)")
				.register(meterRegistry.getIfAvailable(() -> Metrics.globalRegistry));
		this.mailService = mailService;
		this.alertEmail = alertEmail;
	}

	/**
	 * Khi thiếu mẫu, gửi email tới MISSION_ALERT_EMAIL tối đa một lần mỗi giờ.
	 * Giới hạn gửi chạy trong tiến trình hiện tại và bộ đếm đã được đăng ký để theo dõi.
	 */
	void alertOps(Long userId, LocalDate date, long nowMs) {
		long last = lastAlertAt.get();
		if (alertEmail.isBlank() || nowMs - last < ALERT_INTERVAL_MS || !lastAlertAt.compareAndSet(last, nowMs))
			return;
		MailService mail = mailService.getIfAvailable();
		if (mail == null)
			return;
		mail.sendOpsAlert(alertEmail, "[SnapVocab] MISSION_POOL_INSUFFICIENT",
				"Daily Mission could not assign 5 missions (user " + userId + ", " + date + "). "
						+ "Learners get 503 on the missions screen until the catalog is fixed.\n"
						+ "Total since start: " + (long) poolInsufficient.count() + ".\n"
						+ "Check Admin > Nhiệm vụ: every slot needs an active, eligible template (daily_mission.md §4.2).\n"
						+ "Next mail at most 1 hour after this one.");
	}

	public static LocalDate missionDate(Instant instant) {
		return LocalDate.ofInstant(instant, ZONE);
	}

	/**
	 * Gán đúng năm nhiệm vụ vào {@code date}. Nếu đã gán thì trả EXISTING.
	 * Xét điều kiện tại {@code now}, trước khi hành động học thay đổi trạng thái user.
	 * Nếu kho mẫu không đủ, trả POOL_INSUFFICIENT để lớp gọi quyết định và không ghi bộ dở dang.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public Assignment ensureAssigned(Long userId, LocalDate date, Instant now) {
		if (missionRepository.existsByUserIdAndMissionDate(userId, date)) {
			return Assignment.EXISTING;
		}
		Eligibility eligibility = new Eligibility(userId, now);
		Set<MissionTriggerEvent> renderable = clientTriggers();
		List<MissionTemplate> eligible = templateRepository.findByActiveTrueOrderById().stream()
				.filter(t -> renderable.contains(t.getTriggerEvent()))
				.filter(eligibility)
				.toList();
		List<MissionTemplate> chosen = choose(eligible, new HashSet<>(missionRepository.findCodes(userId, date.minusDays(1))));
		if (chosen == null) {
			poolInsufficient.increment();
			log.error("MISSION_POOL_INSUFFICIENT user={} date={}: active catalog cannot fill 5 slots", userId, date);
			alertOps(userId, date, System.currentTimeMillis());
			return Assignment.POOL_INSUFFICIENT;
		}
		User user = userRepository.getReferenceById(userId);
		for (int i = 0; i < chosen.size(); i++) {
			missionRepository.save(UserDailyMission.assign(user, chosen.get(i), date, i + 1));
		}
		return Assignment.ASSIGNED;
	}

	/**
	 * Chọn năm mẫu theo thứ tự slot. Điền slot có ứng viên riêng trước, rồi dùng các mẫu chung còn lại cho slot trống.
	 * Trả null khi vẫn thiếu ứng viên sau bước bổ sung.
	 */
	static List<MissionTemplate> choose(List<MissionTemplate> eligible, Set<String> yesterdayCodes) {
		List<List<MissionTemplate>> one = walk(eligible, pool -> List.of(pickFresh(pool, yesterdayCodes)));
		return one.isEmpty() ? null : one.get(0);
	}

	/**
	 * Liệt kê mọi bộ mà {@link #choose} có thể tạo. Trọng số dương và ưu tiên tránh trùng hôm qua chỉ đổi xác suất.
	 * Trả rỗng nếu không đủ bộ. Admin dùng cùng quy tắc để dự báo.
	 */
	static List<List<MissionTemplate>> outcomes(List<MissionTemplate> eligible) {
		return walk(eligible, pool -> pool);
	}

	/**
	 * Tính coin thấp nhất và cao nhất trong bộ năm nhiệm vụ cho từng nhóm điều kiện của app hiện tại.
	 * Trả null nếu không nhóm nào điền đủ slot. Khi tìm mức cao nhất, tính cả coin quy đổi từ item thưởng.
	 */
	static int[] dailyCoinRange(List<MissionTemplate> active) {
		List<MissionEligibilityRule> gates = Arrays.stream(MissionEligibilityRule.values())
				.filter(r -> r != MissionEligibilityRule.NONE).toList();
		int[] range = null;
		for (int mask = 0; mask < 1 << gates.size(); mask++) {
			Set<MissionEligibilityRule> mix = EnumSet.of(MissionEligibilityRule.NONE);
			for (int g = 0; g < gates.size(); g++) {
				if ((mask & 1 << g) != 0) {
					mix.add(gates.get(g));
				}
			}
			List<MissionTemplate> eligible = active.stream().filter(t -> mix.contains(t.getEligibilityRule())).toList();
			for (List<MissionTemplate> set : outcomes(eligible)) {
				int coin = set.stream().mapToInt(MissionTemplate::getRewardCoin).sum();
				int max = coin + set.stream().filter(t -> t.getRewardItemCode() != null)
						.mapToInt(t -> t.getRewardItemFallbackCoin() == null ? 0 : t.getRewardItemFallbackCoin()).sum();
				range = range == null ? new int[] {coin, max}
						: new int[] {Math.min(range[0], coin), Math.max(range[1], max)};
			}
		}
		return range;
	}

	/** Điền slot theo thứ tự của choose. Hàm branch lấy một mẫu khi gán ngẫu nhiên hoặc toàn bộ ứng viên khi liệt kê kết quả. */
	private static List<List<MissionTemplate>> walk(List<MissionTemplate> eligible,
			Function<List<MissionTemplate>, List<MissionTemplate>> branch) {
		List<Integer> order = new ArrayList<>();
		List<Integer> fallback = new ArrayList<>();
		for (int slot = 0; slot < SLOTS.size(); slot++) {
			(hasOwn(eligible, slot) ? order : fallback).add(slot);
		}
		order.addAll(fallback);
		List<List<MissionTemplate>> results = new ArrayList<>();
		step(0, order, new MissionTemplate[SLOTS.size()], eligible, branch, results);
		return results;
	}

	private static void step(int k, List<Integer> order, MissionTemplate[] picks, List<MissionTemplate> eligible,
			Function<List<MissionTemplate>, List<MissionTemplate>> branch, List<List<MissionTemplate>> results) {
		if (k == order.size()) {
			results.add(List.of(picks));
			return;
		}
		int slot = order.get(k);
		List<MissionTemplate> chosen = Arrays.stream(picks).filter(Objects::nonNull).toList();
		List<MissionTemplate> pool = hasOwn(eligible, slot)
				? candidates(eligible, chosen, t -> SLOTS.get(slot).contains(t.getCategory()))
				: candidates(eligible, chosen, t -> t.getCategory().isCore());
		if (pool.isEmpty()) {
			return; // Bộ mẫu thiếu ứng viên ở nhánh này.
		}
		for (MissionTemplate t : branch.apply(pool)) {
			picks[slot] = t;
			step(k + 1, order, picks, eligible, branch, results);
			picks[slot] = null;
		}
	}

	private static boolean hasOwn(List<MissionTemplate> eligible, int slot) {
		return eligible.stream().anyMatch(t -> SLOTS.get(slot).contains(t.getCategory()));
	}

	private static MissionTemplate pickFresh(List<MissionTemplate> pool, Set<String> yesterdayCodes) {
		List<MissionTemplate> fresh = pool.stream().filter(t -> !yesterdayCodes.contains(t.getCode())).toList();
		return weighted(fresh.isEmpty() ? pool : fresh);
	}

	private static List<MissionTemplate> candidates(List<MissionTemplate> eligible, List<MissionTemplate> chosen,
			Predicate<MissionTemplate> filter) {
		return eligible.stream().filter(filter).filter(t -> !chosen.contains(t)).toList();
	}

	private static MissionTemplate weighted(List<MissionTemplate> pool) {
		long roll = ThreadLocalRandom.current().nextLong(pool.stream().mapToLong(MissionTemplate::getWeight).sum());
		for (MissionTemplate t : pool) {
			roll -= t.getWeight();
			if (roll < 0) {
				return t;
			}
		}
		throw new IllegalStateException("weights must be >= 1");
	}

	/**
	 * Đọc X-Mission-Triggers để lọc trigger app có thể hiển thị. App cũ thiếu header dùng danh sách LEGACY.
	 * Bỏ qua tên lạ. Tác vụ ngoài HTTP dùng toàn bộ trigger.
	 */
	public static Set<MissionTriggerEvent> clientTriggers() {
		if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes request)) {
			return EnumSet.allOf(MissionTriggerEvent.class);
		}
		String header = request.getRequest().getHeader(TRIGGERS_HEADER);
		if (header == null || header.isBlank()) {
			return MissionTriggerEvent.LEGACY;
		}
		Set<MissionTriggerEvent> triggers = EnumSet.noneOf(MissionTriggerEvent.class);
		for (String name : header.split(",")) {
			Arrays.stream(MissionTriggerEvent.values()).filter(t -> t.name().equals(name.trim())).forEach(triggers::add);
		}
		return triggers;
	}

	/**
	 * Danh mục phải đủ năm nhiệm vụ cho cả người học chỉ có điều kiện NONE và app chỉ hiển thị trigger LEGACY.
	 * App mới có thể dùng thêm trigger. Migration DB kiểm tra cùng quy tắc.
	 */
	public static boolean satisfiesInvariant(List<MissionTemplate> activeTemplates) {
		Map<Boolean, Long> byCore = activeTemplates.stream()
				.filter(t -> t.getEligibilityRule() == MissionEligibilityRule.NONE)
				.filter(t -> MissionTriggerEvent.LEGACY.contains(t.getTriggerEvent()))
				.collect(Collectors.partitioningBy(t -> t.getCategory().isCore(), Collectors.counting()));
		long core = byCore.get(true);
		return core >= 4 && (byCore.get(false) >= 1 || core >= 5);
	}

	/**
	 * Tìm nhiệm vụ đang mở theo ngày và trigger của hành động học. Kiểm tra điều kiện và sourceKey
	 * để mỗi hành động chỉ được tính một lần cho từng nhiệm vụ.
	 * Ngày chưa gán nhiệm vụ sẽ không có dòng để cập nhật. Lỗi ràng buộc làm rollback cả hành động học.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void apply(Long userId, LocalDate date, MissionTriggerEvent trigger, String sourceKey, MissionFacts facts,
			Instant actionInstant) {
		for (UserDailyMission mission : missionRepository.findOpenForUpdate(userId, date, trigger)) {
			if (!mission.accepts(facts)
					|| progressLogRepository.existsByUserDailyMissionIdAndSourceKey(mission.getId(), sourceKey)) {
				continue;
			}
			if (trigger == MissionTriggerEvent.TOPIC_ITEM_CREATED) {
				// Một từ chỉ được tính một lần trong suốt quá trình học cho nhóm nhiệm vụ thêm từ.
				if (!facts.quizReady() || wordCreditRepository.existsByUserIdAndWordHash(userId, facts.wordHash())) {
					continue;
				}
				wordCreditRepository.save(UserWordCredit.builder()
						.user(mission.getUser())
						.wordHash(facts.wordHash())
						.userDailyMission(mission)
						.createdAt(actionInstant)
						.build());
			}
			progressLogRepository.save(UserDailyMissionProgressLog.builder()
					.userDailyMission(mission)
					.sourceKey(sourceKey)
					.build());
			mission.advance(actionInstant);
		}
	}

	/**
	 * Chuẩn hóa từ theo NFC, bỏ khoảng trắng hai đầu, gộp khoảng trắng và chuyển chữ thường trước khi băm SHA-256.
	 * Dùng khoảng trắng Unicode để từ dán từ nguồn khác vẫn được nhận diện trùng.
	 */
	public static byte[] wordHash(String targetWord) {
		String normalized = Normalizer.normalize(targetWord, Normalizer.Form.NFC)
				.replaceAll("(?U)\\s+", " ")
				.strip()
				.toLowerCase(Locale.ROOT);
		try {
			return MessageDigest.getInstance("SHA-256").digest(normalized.getBytes(StandardCharsets.UTF_8));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 is required by every JVM", e);
		}
	}

	/** Tính điều kiện khi cần và ghi nhớ kết quả từng quy tắc trong lần xét. */
	private final class Eligibility implements Predicate<MissionTemplate> {

		private final Long userId;
		private final Instant now;
		private final Map<MissionEligibilityRule, Boolean> cache = new EnumMap<>(MissionEligibilityRule.class);
		private List<UserItem> owned;
		private Integer studyCards;

		Eligibility(Long userId, Instant now) {
			this.userId = userId;
			this.now = now;
		}

		@Override
		public boolean test(MissionTemplate template) {
			if (template.getEligibilityRule() == MissionEligibilityRule.HAS_STUDY_CARDS_FOR_TARGET) {
				return studyCards() >= template.getTargetValue();
			}
			return cache.computeIfAbsent(template.getEligibilityRule(), this::evaluate);
		}

		/** Đọc một lần số thẻ từ hàng đợi học hôm nay. Dùng 0 nếu thiếu StudyService. */
		private int studyCards() {
			if (studyCards == null) {
				StudyService study = studyService.getIfAvailable();
				studyCards = study == null ? 0 : study.getToday(userId).sessionCount();
			}
			return studyCards;
		}

		private boolean evaluate(MissionEligibilityRule rule) {
			return switch (rule) {
				case NONE -> true;
				case HAS_IDLE_XP_BOOSTER -> owned().stream()
						.anyMatch(ui -> ui.getItemType() == ShopItemType.XP_BOOSTER && ui.getQuantity() >= 1)
						&& activationRepository.findFirstByUserIdAndExpiresAtAfterOrderByExpiresAtDesc(userId, now).isEmpty();
				case HAS_PURCHASABLE_ITEM -> {
					User user = userRepository.getReferenceById(userId);
					Map<Long, Integer> quantities = owned().stream()
							.collect(Collectors.toMap(ui -> ui.getItem().getId(), UserItem::getQuantity));
					// Hiển thị số lượt giữ streak sau khi đã tính phần cần dùng, giống số lượng trên Shop.
					quantities.putAll(streakFreezeService.unitsLeft(user, owned(), missionDate(now)));
					yield shopItemRepository.findCatalog(now, null).stream()
							.anyMatch(item -> ShopPurchasePolicy.canBuyNow(item, quantities.getOrDefault(item.getId(), 0),
									user.getCoin(), now));
				}
				case HAS_STUDY_CARDS_FOR_TARGET -> throw new IllegalStateException("depends on the template: see test()");
			};
		}

		private List<UserItem> owned() {
			if (owned == null) {
				owned = userItemRepository.findAllByUserId(userId);
			}
			return owned;
		}
	}
}
