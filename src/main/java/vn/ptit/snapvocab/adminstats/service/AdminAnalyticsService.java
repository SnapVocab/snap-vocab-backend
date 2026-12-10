package vn.ptit.snapvocab.adminstats.service;

import static vn.ptit.snapvocab.adminstats.service.AdminOverviewService.byDay;
import static vn.ptit.snapvocab.adminstats.service.AdminOverviewService.n;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.Cards;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.Cohort;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.Economy;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.Freeze;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.Funnel;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.HardWord;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.ItemSales;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.Latency;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.Learning;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.LearningDay;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.MissionCoin;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.Previous;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.QuizSessions;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.Ratings;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.RecallByLearner;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.Reliability;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.Retention;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.Scan;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.Segment;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.SegmentId;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.TopicStat;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO.UnmappedLabel;
import vn.ptit.snapvocab.adminstats.dto.StatsDTOs.CoinDay;
import vn.ptit.snapvocab.adminstats.dto.StatsDTOs.ErrorCount;
import vn.ptit.snapvocab.adminstats.dto.StatsDTOs.ScanDay;
import vn.ptit.snapvocab.adminstats.dto.StatsDTOs.Thresholds;
import vn.ptit.snapvocab.adminstats.repository.AdminStatsRepository;
import vn.ptit.snapvocab.adminstats.repository.AdminStatsRepository.CodeCount;
import vn.ptit.snapvocab.adminstats.repository.AdminStatsRepository.CoinDayRow;
import vn.ptit.snapvocab.adminstats.repository.AdminStatsRepository.CohortActive;
import vn.ptit.snapvocab.adminstats.repository.AdminStatsRepository.CohortSize;
import vn.ptit.snapvocab.adminstats.repository.AdminStatsRepository.DayCount;
import vn.ptit.snapvocab.adminstats.repository.AdminStatsRepository.FreezeRow;
import vn.ptit.snapvocab.adminstats.repository.AdminStatsRepository.FunnelRow;
import vn.ptit.snapvocab.adminstats.repository.AdminStatsRepository.HardRow;
import vn.ptit.snapvocab.adminstats.repository.AdminStatsRepository.ItemLapses;
import vn.ptit.snapvocab.adminstats.repository.AdminStatsRepository.LearnerRecallRow;
import vn.ptit.snapvocab.adminstats.repository.AdminStatsRepository.Percentiles;
import vn.ptit.snapvocab.adminstats.repository.AdminStatsRepository.QuizDayRow;
import vn.ptit.snapvocab.adminstats.repository.AdminStatsRepository.QuizSessionsRow;
import vn.ptit.snapvocab.adminstats.repository.AdminStatsRepository.RatingDayRow;
import vn.ptit.snapvocab.adminstats.repository.AdminStatsRepository.ScanDayRow;
import vn.ptit.snapvocab.adminstats.repository.AdminStatsRepository.SegmentRow;
import vn.ptit.snapvocab.adminstats.repository.AdminStatsRepository.StateCount;
import vn.ptit.snapvocab.adminstats.repository.AdminStatsRepository.StreakRow;
import vn.ptit.snapvocab.common.exception.BadRequestAlertException;
import vn.ptit.snapvocab.progress.service.ProgressService;
import vn.ptit.snapvocab.quiz.service.QuizContentResolver;
import vn.ptit.snapvocab.quiz.service.QuizContentResolver.ItemContent;
import vn.ptit.snapvocab.quiz.service.QuizService;
import vn.ptit.snapvocab.scan.config.ScanProperties;
import vn.ptit.snapvocab.scan.domain.enumeration.ScanErrorCode;
import vn.ptit.snapvocab.vocab.domain.Topic;
import vn.ptit.snapvocab.vocab.repository.TopicRepository;

/**
 * Tính Analytics theo khoảng ngày được chọn khi nhận request.
 * Client nhận số liệu cùng ngưỡng. Chỉ số giữ chân dùng khoảng riêng, độc lập với {@code days}.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminAnalyticsService {

	static final Set<Integer> DAYS = Set.of(7, 30, 90);
	static final int HARD_WORDS = 20;
	static final int COHORT_WEEKS = 8;
	static final int STREAK_DAYS = 30;
	// ponytail: 2,000 resamples × learners per call; fine to tens of thousands of learners, cache if that grows.
	static final int BOOTSTRAP_SAMPLES = 2000;
	static final long BOOTSTRAP_SEED = 20261129L;

	private final AdminStatsRepository stats;
	private final TopicRepository topicRepository;
	private final QuizContentResolver quizContentResolver;
	private final ScanProperties scanProperties;
	private final Clock clock;

	/** Tính các chỉ số của kỳ đang xem và kỳ trước cùng độ dài để client so sánh. */
	public AdminAnalyticsDTO analytics(int days) {
		if (!DAYS.contains(days)) {
			throw new BadRequestAlertException("days must be 7, 30 or 90");
		}
		Instant now = clock.instant();
		StatsWindow w = StatsWindow.at(now, ProgressService.ZONE);
		Instant start = w.start(w.from(days));
		Instant end = w.end(w.today());
		Instant prevStart = w.start(w.from(2 * days));
		List<String> dates = w.days(days);
		return new AdminAnalyticsDTO(now, days, learning(w, dates, start, end, now), retention(w),
				economy(dates, prevStart, start, end), scan(dates, start, end), previous(w, days, prevStart, start),
				n(stats.countInternal()), Thresholds.APPROVED);
	}

	/** B4: lấy tổng KPI của N ngày ngay trước kỳ hiện tại để so hai kỳ cùng độ dài. */
	private Previous previous(StatsWindow w, int days, Instant prevStart, Instant prevEnd) {
		LocalDate from = w.from(2 * days);
		LocalDate to = w.from(days).minusDays(1);
		long coinIn = 0;
		long coinOut = 0;
		for (CoinDayRow r : stats.coinPerDay(prevStart, prevEnd)) {
			coinIn += n(r.getCoinIn());
			coinOut += n(r.getCoinOut());
		}
		return new Previous(n(stats.countActiveLearners(from, to)),
				stats.reviewsPerDay(from, to).stream().mapToLong(r -> n(r.getCount())).sum(),
				stats.newWordsPerDay(prevStart, prevEnd).stream().mapToLong(r -> n(r.getCount())).sum(),
				stats.quizPerDay(prevStart, prevEnd).stream().mapToLong(r -> n(r.getAnswers())).sum(), coinIn, coinOut,
				n(stats.funnel(prevStart, prevEnd).getSubmitted()));
	}

	private Learning learning(StatsWindow w, List<String> dates, Instant start, Instant end, Instant now) {
		LocalDate from = w.from(dates.size());
		Map<String, Long> reviews = byDay(stats.reviewsPerDay(from, w.today()), DayCount::getDay, DayCount::getCount);
		Map<String, Long> newWords = byDay(stats.newWordsPerDay(start, end), DayCount::getDay, DayCount::getCount);
		Map<String, QuizDayRow> quiz = byDay(stats.quizPerDay(start, end), QuizDayRow::getDay, Function.identity());
		Map<String, Long> learners = byDay(stats.activePerDay(from, w.today()), DayCount::getDay, DayCount::getCount);
		List<RatingDayRow> ratingRows = stats.ratingsPerDay(from, w.today());
		Map<String, RatingDayRow> rated = byDay(ratingRows, RatingDayRow::getDay, Function.identity());
		List<LearningDay> daily = dates.stream().map(d -> {
			QuizDayRow q = quiz.get(d);
			Ratings r = rated.containsKey(d) ? ratings(List.of(rated.get(d))) : null;
			long recalled = r == null ? 0 : r.hard() + r.good() + r.easy();
			return new LearningDay(d, reviews.getOrDefault(d, 0L), newWords.getOrDefault(d, 0L),
					q == null ? 0 : n(q.getAnswers()), q == null ? 0 : n(q.getCorrect()), learners.getOrDefault(d, 0L),
					r == null ? 0 : recalled + r.again(), recalled);
		}).toList();
		List<TopicStat> topics = stats.topicAccuracy(start, end).stream()
				.map(r -> new TopicStat(n(r.getCollectionId()), n(r.getRootId()), r.getRootName(), n(r.getTopicId()),
						r.getName(), n(r.getAnswers()), n(r.getCorrect()), n(r.getLearners())))
				.toList();
		QuizSessionsRow s = stats.quizSessions(start, end, now.minus(QuizService.SESSION_TTL));
		return new Learning(
				cards(stats.cardStates(LocalDateTime.ofInstant(now, ZoneOffset.UTC)), n(stats.countOwnWordsNeverReviewed())),
				daily, n(stats.countActiveLearners(from, w.today())), ratings(ratingRows),
				recallByLearner(stats.recallPerLearner(from, w.today())),
				new QuizSessions(n(s.getCompleted()), n(s.getCancelled()), n(s.getExpired()), n(s.getInProgress())),
				n(stats.countQuizLearners(start, end)), topics, hardWords(stats.hardItems(start, end)));
	}

	/**
	 * Tính tỷ lệ nhớ riêng cho từng người học rồi lấy trung bình. Khoảng 95% được tính bằng bootstrap lấy mẫu theo người.
	 * Seed cố định và thứ tự theo ID giúp cùng dữ liệu cho cùng kết quả.
	 */
	static RecallByLearner recallByLearner(List<LearnerRecallRow> rows) {
		double[] rates = rows.stream().filter(r -> n(r.getRated()) > 0)
				.mapToDouble(r -> (double) n(r.getRecalled()) / n(r.getRated())).toArray();
		if (rates.length == 0) {
			return new RecallByLearner(0, null, null, null);
		}
		Random random = new Random(BOOTSTRAP_SEED);
		double[] means = new double[BOOTSTRAP_SAMPLES];
		for (int b = 0; b < BOOTSTRAP_SAMPLES; b++) {
			double total = 0;
			for (int i = 0; i < rates.length; i++) {
				total += rates[random.nextInt(rates.length)];
			}
			means[b] = total / rates.length;
		}
		Arrays.sort(means);
		return new RecallByLearner(rates.length, Arrays.stream(rates).average().orElseThrow(),
				means[(int) (0.025 * BOOTSTRAP_SAMPLES)], means[(int) (0.975 * BOOTSTRAP_SAMPLES) - 1]);
	}

	/** Cộng số lượt chấm theo nhóm rating cho một ngày hoặc cả kỳ. */
	static Ratings ratings(List<RatingDayRow> rows) {
		long[] t = new long[6];
		for (RatingDayRow r : rows) {
			t[0] += n(r.getAgain());
			t[1] += n(r.getHard());
			t[2] += n(r.getGood());
			t[3] += n(r.getEasy());
			t[4] += n(r.getFirstReviews());
			t[5] += n(r.getUnrated());
		}
		return new Ratings(t[0], t[1], t[2], t[3], t[4], t[5]);
	}

	/** Từ riêng chưa ôn được tính là thẻ mới. Thẻ ôn được tách theo ngưỡng độ ổn định đã thuộc. */
	static Cards cards(List<StateCount> rows, long neverReviewed) {
		long[] total = new long[5];
		long mastered = 0;
		long due = 0;
		for (StateCount r : rows) {
			if (r.getState() != null && r.getState() >= 0 && r.getState() < total.length) {
				total[r.getState()] = n(r.getTotal());
			}
			mastered += n(r.getMastered());
			due += n(r.getDue());
		}
		return new Cards(total[0] + neverReviewed, total[1], total[3], total[2] - mastered, mastered, total[4], due);
	}

	/** Giữ thứ tự theo truy vấn thẻ khó và bỏ thẻ không còn xác định được từ chính. */
	private List<HardWord> hardWords(List<HardRow> rows) {
		if (rows.isEmpty()) {
			return List.of();
		}
		Map<Long, Topic> topics = topicRepository.findAllById(rows.stream().map(HardRow::getTopicId).distinct().toList())
				.stream().collect(Collectors.toMap(Topic::getId, Function.identity()));
		Map<Long, Long> lapses = stats.lapses(rows.stream().map(HardRow::getItemId).toList()).stream()
				.collect(Collectors.toMap(ItemLapses::getItemId, r -> n(r.getLapses())));
		List<HardWord> words = new ArrayList<>();
		for (HardRow r : rows) {
			Topic topic = topics.get(r.getTopicId());
			String word = topic == null ? null
					: quizContentResolver.resolveQuizReady(topic, r.getItemId()).map(ItemContent::targetWord).orElse(null);
			if (word == null) {
				continue;
			}
			words.add(new HardWord(word, n(r.getCollectionId()), n(r.getRootId()), n(r.getTopicId()), r.getTopicName(),
					n(r.getAnswers()), n(r.getWrong()), n(lapses.get(r.getItemId())), n(r.getLearners())));
			if (words.size() == HARD_WORDS) {
				break;
			}
		}
		return words;
	}

	private Retention retention(StatsWindow w) {
		LocalDate firstMonday = firstMonday(w.today());
		Instant firstMondayStart = w.start(firstMonday);
		// Xếp user vào nhóm ít hoạt động nếu ngày học gần nhất nằm trong ngày 8–30, tính hôm nay là ngày 1.
		SegmentRow s = stats.segments(w.start(w.today().minusDays(1)), w.start(w.today()), w.start(w.from(30)),
				w.start(w.from(7)));
		FreezeRow freeze = stats.freezeDays(w.from(30), w.today());
		return new Retention(n(stats.countActivated()),
				cohorts(firstMonday, stats.cohortSizes(firstMonday, firstMondayStart),
						stats.cohortActivity(firstMonday, firstMondayStart)),
				longestReached(stats.longestStreaks()),
				longestReached(stats.currentStreaks(w.today(), w.today().minusDays(1))),
				new Freeze(n(freeze.getDays()), n(freeze.getLearners())),
				List.of(new Segment(SegmentId.STREAK_AT_RISK, n(s.getStreakAtRisk())),
						new Segment(SegmentId.IDLE_8_30, n(s.getIdle())),
						new Segment(SegmentId.NEVER_STUDIED, n(s.getNeverStudied())),
						new Segment(SegmentId.PENDING_EMAIL, n(s.getPendingEmail()))));
	}

	/** Lấy thứ Hai của tuần đăng ký cũ nhất trong tám tuần. Tuần cuối là tuần hiện tại. */
	static LocalDate firstMonday(LocalDate today) {
		return today.with(DayOfWeek.MONDAY).minusWeeks(COHORT_WEEKS - 1L);
	}

	/** Nhóm đăng ký thứ k có 8 − k tuần theo dõi. Tuần 0 là tuần đăng ký, bỏ dữ liệu ngoài khoảng. */
	static List<Cohort> cohorts(LocalDate firstMonday, List<CohortSize> sizes, List<CohortActive> activity) {
		long[] size = new long[COHORT_WEEKS];
		long[][] active = new long[COHORT_WEEKS][COHORT_WEEKS];
		for (CohortSize r : sizes) {
			if (r.getCohort() != null && r.getCohort() >= 0 && r.getCohort() < COHORT_WEEKS) {
				size[r.getCohort()] = n(r.getCount());
			}
		}
		for (CohortActive r : activity) {
			int k = r.getCohort() == null ? -1 : r.getCohort();
			int week = r.getWeek() == null ? -1 : r.getWeek() - k;
			if (k >= 0 && k < COHORT_WEEKS && week >= 0 && week < COHORT_WEEKS - k) {
				active[k][week] = n(r.getLearners());
			}
		}
		List<Cohort> cohorts = new ArrayList<>();
		for (int k = 0; k < COHORT_WEEKS; k++) {
			cohorts.add(new Cohort(firstMonday.plusWeeks(k).toString(), size[k],
					Arrays.stream(active[k], 0, COHORT_WEEKS - k).boxed().toList()));
		}
		return cohorts;
	}

	/** Chỉ số d − 1 chứa số người giữ streak ít nhất d ngày. Gộp từ 30 ngày trở lên. */
	static List<Long> longestReached(List<StreakRow> rows) {
		long[] reached = new long[STREAK_DAYS];
		for (StreakRow r : rows) {
			int d = Math.min(r.getDays() == null ? 0 : r.getDays(), STREAK_DAYS);
			for (int i = 0; i < d; i++) {
				reached[i] += n(r.getCount());
			}
		}
		return Arrays.stream(reached).boxed().toList();
	}

	private Economy economy(List<String> dates, Instant prevStart, Instant start, Instant end) {
		Map<String, CoinDayRow> coins = byDay(stats.coinPerDay(start, end), CoinDayRow::getDay, Function.identity());
		List<CoinDay> daily = dates.stream().map(d -> {
			CoinDayRow r = coins.get(d);
			return r == null ? new CoinDay(d, 0, 0) : new CoinDay(d, n(r.getCoinIn()), n(r.getCoinOut()));
		}).toList();
		return new Economy(daily,
				stats.coinInByMission(start, end).stream().map(r -> new MissionCoin(r.getCode(), n(r.getCoin()))).toList(),
				n(stats.coinInByBadges(start, end)), n(stats.adjustments(start, end)),
				stats.sales(prevStart, start, end).stream()
						.map(r -> new ItemSales(r.getCode(), n(r.getPurchases()), n(r.getCoin()), n(r.getPrevPurchases())))
						.toList(),
				n(stats.circulation()));
	}

	private Scan scan(List<String> dates, Instant start, Instant end) {
		Map<String, ScanDayRow> scans = byDay(stats.scanPerDay(start, end), ScanDayRow::getDay, Function.identity());
		List<ScanDay> daily = dates.stream().map(d -> {
			ScanDayRow r = scans.get(d);
			return r == null ? new ScanDay(d, 0, 0) : new ScanDay(d, n(r.getDone()), n(r.getFailed()));
		}).toList();
		FunnelRow f = stats.funnel(start, end);
		// Để trống bước lưu từ nếu hệ thống chưa có dữ liệu nối từ đã lưu với lượt scan nguồn.
		Long saved = n(stats.savedSourceLive()) > 0 ? n(f.getSaved()) : null;
		Map<String, Long> reliability = stats.labelsByReliability(start, end).stream()
				.collect(Collectors.toMap(CodeCount::getCode, CodeCount::getCount));
		Percentiles latency = stats.scanLatency(start, end);
		return new Scan(AdminOverviewService.scanConfig(scanProperties), stats.latestModel(start, end), daily,
				new Funnel(n(f.getSubmitted()), n(f.getDone()), n(f.getWithLabels()), n(f.getWithWord()), saved),
				new Reliability(n(reliability.get("HIGH")), n(reliability.get("MEDIUM")), n(reliability.get("LOW"))),
				new Latency(latency.getP50(), latency.getP95(), latency.getP99()),
				stats.scanErrors(start, end).stream()
						.map(r -> new ErrorCount(ScanErrorCode.valueOf(r.getCode()), n(r.getCount()))).toList(),
				n(stats.quotaHitLearners(start, end)),
				stats.unmappedLabels(start, end).stream()
						.map(r -> new UnmappedLabel(r.getLabel(), n(r.getScans()), n(r.getLearners()), r.getLastSeen()))
						.toList());
	}
}
