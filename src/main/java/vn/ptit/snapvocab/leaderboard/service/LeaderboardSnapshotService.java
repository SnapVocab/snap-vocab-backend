package vn.ptit.snapvocab.leaderboard.service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.ptit.snapvocab.leaderboard.domain.LeaderboardSnapshot;
import vn.ptit.snapvocab.leaderboard.domain.LeaderboardWindow;
import vn.ptit.snapvocab.leaderboard.repository.LeaderboardRepository;
import vn.ptit.snapvocab.xp.domain.XpSourceType;

/**
 * Tính và cache bảng xếp hạng theo kỳ. Mỗi kỳ tổng hợp sổ XP tối đa một lần trong mỗi chu kỳ làm mới
 * để nhiều request đọc cùng một snapshot.
 */
@Slf4j
@Service
public class LeaderboardSnapshotService {

	/** Chỉ cộng XP từ ôn thẻ và quiz, gồm XP thêm do booster. Loại XP từ nhiệm vụ và huy hiệu khỏi bảng xếp hạng. */
	public static final Set<XpSourceType> COUNTED_SOURCES = EnumSet.of(XpSourceType.FLASHCARD_REVIEW, XpSourceType.QUIZ);
	static final List<String> SOURCE_NAMES = COUNTED_SOURCES.stream().map(Enum::name).toList();
	/** Thời gian một request chờ instance khác tính snapshot lần đầu. */
	static final Duration COLD_WAIT = Duration.ofSeconds(10);

	private final LeaderboardRepository repository;
	private final LeaderboardSnapshotStore store;
	private final Clock clock;
	private final TransactionTemplate readTransaction;
	private final Duration refreshInterval;
	private final MeterRegistry meterRegistry;
	private final Counter refreshFailed;

	public LeaderboardSnapshotService(LeaderboardRepository repository, LeaderboardSnapshotStore store, Clock clock,
			PlatformTransactionManager transactionManager, ObjectProvider<MeterRegistry> meterRegistry,
			@Value("${leaderboard.refresh-interval-ms:60000}") long refreshIntervalMs) {
		this.repository = repository;
		this.store = store;
		this.clock = clock;
		// Các truy vấn điểm và thứ hạng phải đọc cùng trạng thái sổ XP.
		this.readTransaction = new TransactionTemplate(transactionManager);
		this.readTransaction.setReadOnly(true);
		this.readTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
		this.refreshInterval = Duration.ofMillis(refreshIntervalMs);
		this.meterRegistry = meterRegistry.getIfAvailable(() -> Metrics.globalRegistry);
		// Tăng bộ đếm leaderboard_refresh_failed_total mỗi khi không làm mới được snapshot.
		this.refreshFailed = Counter.builder("leaderboard.refresh.failed")
				.description("Leaderboard refresh job runs that threw")
				.register(this.meterRegistry);
	}

	/** Đọc snapshot của kỳ. Nếu thiếu hoặc kỳ vừa đủ điều kiện chốt, lấy khóa và tính lại. */
	public LeaderboardSnapshot get(LeaderboardWindow window) {
		LeaderboardSnapshot cached = store.get(window.key());
		if (cached != null && !finalizable(window, cached)) {
			return cached;
		}
		LeaderboardSnapshot fresh = store.withLock(COLD_WAIT, () -> {
			LeaderboardSnapshot again = store.get(window.key());
			if (again != null && !finalizable(window, again)) {
				return again; // Đọc lại sau khi lấy khóa vì job nền hoặc request khác có thể đã ghi snapshot.
			}
			return computeAndStore(window, "request");
		});
		if (fresh != null) {
			return fresh;
		}
		if (cached != null) {
			return cached; // Nếu khóa còn bận sau thời gian chờ, ưu tiên trả snapshot cũ đã có.
		}
		throw new IllegalStateException("Leaderboard snapshot unavailable: " + window.key());
	}

	/** Kỳ đã qua cần tính lần cuối nếu snapshot trước được dựng trong khoảng chờ chốt. */
	private boolean finalizable(LeaderboardWindow window, LeaderboardSnapshot snapshot) {
		return !window.live() && !snapshot.complete()
				&& !clock.instant().isBefore(window.end().plus(LeaderboardWindow.GRACE));
	}

	/**
	 * Khóa hoặc mở khóa tài khoản ảnh hưởng cả kỳ hiện tại và kỳ đã chốt.
	 * Đánh dấu cache cũ sau khi transaction commit để {@link #refresh} tính lại ở lượt tiếp theo.
	 */
	public void eligibilityChanged() {
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					markStale();
				}
			});
		} else {
			markStale();
		}
	}

	private void markStale() {
		try {
			store.markStale(LeaderboardWindow.previousWeek(clock.instant()).ttl());
		} catch (RuntimeException e) {
			// Nếu không đánh dấu được cache cũ, quy tắc khóa tài khoản vẫn áp dụng và snapshot sẽ đổi khi hết hạn.
			log.warn("Could not mark the leaderboard stale", e);
		}
	}

	/** Làm mới snapshot hiện tại và chốt kỳ đã đóng. Mỗi lượt chỉ một instance lấy khóa để chạy. */
	@Scheduled(fixedDelayString = "${leaderboard.refresh-interval-ms:60000}",
			initialDelayString = "${leaderboard.refresh-interval-ms:60000}")
	/** Làm mới các snapshot cần giữ theo thời điểm hiện tại. */
	public void refresh() {
		try {
			store.withLock(Duration.ZERO, () -> {
				// Đọc cờ làm mới dưới khóa trước khi query để áp dụng thay đổi trạng thái tài khoản đã commit.
				boolean stale = store.takeStale();
				try {
					refreshDue(clock.instant(), stale);
				} catch (RuntimeException e) {
					if (stale) {
						markStale(); // Để lượt làm mới tiếp theo thử lại.
					}
					throw e;
				}
				return null;
			});
		} catch (RuntimeException e) {
			refreshFailed.increment();
			log.warn("Leaderboard refresh failed", e);
		}
	}

	private void refreshDue(Instant now, boolean stale) {
		List<LeaderboardWindow> due = new ArrayList<>();
		LeaderboardWindow live = LeaderboardWindow.live(now);
		LeaderboardSnapshot current = store.get(live.key());
		// Kiểm tra lại dưới khóa vì instance khác có thể vừa làm mới xong.
		if (stale || current == null || current.computedAt().isBefore(now.minus(refreshInterval.dividedBy(2)))) {
			due.add(live);
		}
		List<LeaderboardWindow> closed = new ArrayList<>();
		LeaderboardWindow.baseline(now).ifPresent(closed::add);
		closed.add(LeaderboardWindow.previousWeek(now));
		for (LeaderboardWindow window : closed) {
			LeaderboardSnapshot snapshot = store.get(window.key());
			if (stale || snapshot == null || !snapshot.complete()) {
				due.add(window);
			}
		}
		// Tính tất cả kỳ trước khi lưu để thứ hạng hiện tại và mốc so sánh đổi cùng lượt.
		Map<LeaderboardWindow, LeaderboardSnapshot> fresh = new LinkedHashMap<>();
		for (LeaderboardWindow window : due) {
			fresh.put(window, timedCompute(window, "job"));
		}
		fresh.forEach((window, snapshot) -> store.put(window.key(), snapshot, window.ttl()));
	}

	private LeaderboardSnapshot computeAndStore(LeaderboardWindow window, String trigger) {
		LeaderboardSnapshot snapshot = timedCompute(window, trigger);
		store.put(window.key(), snapshot, window.ttl());
		return snapshot;
	}

	private LeaderboardSnapshot timedCompute(LeaderboardWindow window, String trigger) {
		Timer.Sample sample = Timer.start(meterRegistry);
		LeaderboardSnapshot snapshot = compute(window);
		sample.stop(meterRegistry.timer("leaderboard.refresh", "window", window.live() ? "live" : "closed",
				"trigger", trigger));
		log.info("Leaderboard {} computed: {} participants", window.key(), snapshot.entries().size());
		return snapshot;
	}

	LeaderboardSnapshot compute(LeaderboardWindow window) {
		Instant computedAt = clock.instant();
		return readTransaction.execute(status -> {
			Map<Long, Long> peak = repository.peakHourXp(window.start(), window.end(), SOURCE_NAMES).stream()
					.collect(Collectors.toMap(LeaderboardRepository.PeakRow::getUserId,
							LeaderboardRepository.PeakRow::getPeakHourXp));
			List<LeaderboardSnapshot.Entry> unranked = repository
					.weeklyScores(window.start(), window.end(), SOURCE_NAMES).stream()
					.map(r -> new LeaderboardSnapshot.Entry(r.getUserId(), r.getScore(),
							Instant.EPOCH.plus(r.getReachedAtMicros(), ChronoUnit.MICROS), 0, false, r.getReviewXp(),
							r.getQuizXp(), r.getBonusXp(), r.getEvents().intValue(), r.getActiveDays().intValue(),
							r.getReviewDays().intValue(), peak.getOrDefault(r.getUserId(), 0L)))
					.toList();
			return new LeaderboardSnapshot(window.weekStart(), window.end(), window.live(), computedAt,
					window.completeAt(computedAt), repository.countEligibleLearners(), LeaderboardRanking.rank(unranked));
		});
	}
}
