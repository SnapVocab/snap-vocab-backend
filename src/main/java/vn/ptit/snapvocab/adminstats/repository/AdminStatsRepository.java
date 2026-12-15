package vn.ptit.snapvocab.adminstats.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import vn.ptit.snapvocab.user.domain.User;

/**
 * Tổng hợp số liệu cho Dashboard và Analytics từ các bảng nghiệp vụ.
 * Áp cùng bộ lọc bỏ admin và user nội bộ trước khi đếm, để tử số, mẫu số và các kỳ so sánh cùng phạm vi.
 * Thời điểm lưu theo UTC. Cộng bảy giờ để gom theo ngày Việt Nam.
 */
public interface AdminStatsRepository extends Repository<User, Long> {

	/** Áp bộ lọc tài khoản nội bộ theo trạng thái hiện tại, kể cả khi tính dữ liệu các kỳ trước. */
	String LEARNER = " NOT IN (SELECT ua.user_id FROM user_authorities ua WHERE ua.authority_name = 'ROLE_ADMIN'"
			+ " UNION SELECT iu.id FROM users iu WHERE iu.is_internal = TRUE)";

	/** Đếm tài khoản bật is_internal nhưng không có ROLE_ADMIN. Số này dùng để cho biết bao nhiêu tài khoản nội bộ bị loại riêng. */
	@Query(value = "SELECT COUNT(*) FROM users u WHERE u.is_internal = TRUE AND u.id NOT IN"
			+ " (SELECT ua.user_id FROM user_authorities ua WHERE ua.authority_name = 'ROLE_ADMIN')", nativeQuery = true)
	Long countInternal();

	/** Đếm người học đã xác minh tài khoản. Dùng bộ lọc LEARNER để loại admin và tài khoản nội bộ. */
	@Query(value = "SELECT COUNT(*) FROM users u WHERE u.activated = TRUE AND u.id" + LEARNER, nativeQuery = true)
	Long countActivated();

	/** Đếm user khác nhau có sự kiện học trong khoảng ngày, gồm cả hai đầu. Một user học nhiều lần vẫn được tính một lần. */
	@Query(value = """
			SELECT COUNT(DISTINCT e.user_id) FROM learning_events e
			WHERE e.learning_date BETWEEN :from AND :to AND e.user_id""" + LEARNER, nativeQuery = true)
	Long countActiveLearners(@Param("from") LocalDate from, @Param("to") LocalDate to);

	/** Nhóm learning_events theo ngày học và đếm user khác nhau trong từng ngày. Ngày không có sự kiện không sinh dòng. */
	@Query(value = """
			SELECT DATE_FORMAT(e.learning_date, '%Y-%m-%d') AS day, COUNT(DISTINCT e.user_id) AS count
			FROM learning_events e
			WHERE e.learning_date BETWEEN :from AND :to AND e.user_id""" + LEARNER + """

			GROUP BY e.learning_date""", nativeQuery = true)
	List<DayCount> activePerDay(@Param("from") LocalDate from, @Param("to") LocalDate to);

	/**
	 * Dùng các truy vấn con để trả năm chỉ số trên cùng một dòng.
	 * Đếm thẻ mới ở bộ cá nhân theo thời điểm tạo, lượt ôn theo ngày học và quiz theo thời điểm hoàn thành.
	 * Nhiệm vụ COMPLETED hoặc CLAIMED đều tính là xong. Nhóm theo user để đếm người đã xong đủ năm nhiệm vụ.
	 */
	@Query(value = """
			SELECT
			  (SELECT COUNT(*) FROM topic_items ti JOIN topics t ON t.id = ti.topic_id
			     JOIN collections c ON c.id = t.collection_id
			     WHERE c.type = 'USER' AND ti.created_at >= :start AND ti.created_at < :end AND c.owner_id""" + LEARNER + """
			) AS newWords,
			  (SELECT COUNT(*) FROM learning_events e
			     WHERE e.learning_date = :day AND e.event_type = 'SRS_REVIEW_COMPLETED' AND e.user_id""" + LEARNER + """
			) AS reviews,
			  (SELECT COUNT(*) FROM quizzes q
			     WHERE q.status = 'COMPLETED' AND q.completed_at >= :start AND q.completed_at < :end
			       AND q.user_id""" + LEARNER + """
			) AS quizzes,
			  (SELECT COUNT(*) FROM user_daily_missions m
			     WHERE m.mission_date = :day AND m.status IN ('COMPLETED', 'CLAIMED') AND m.user_id""" + LEARNER + """
			) AS missionsCompleted,
			  (SELECT COUNT(*) FROM (SELECT m.user_id FROM user_daily_missions m
			       WHERE m.mission_date = :day AND m.user_id""" + LEARNER + """

			       GROUP BY m.user_id HAVING SUM(m.status IN ('COMPLETED', 'CLAIMED')) = 5) full_sets) AS fullSets
			""", nativeQuery = true)
	TodayRow today(@Param("day") LocalDate day, @Param("start") Instant start, @Param("end") Instant end);

	/**
	 * Gom theo ngày tạo job sau khi đổi UTC sang giờ Việt Nam. Đếm DONE và FAILED riêng.
	 * Bỏ QUOTA_EXCEEDED khỏi cột lỗi vì yêu cầu hết lượt chưa thực hiện nhận diện.
	 */
	@Query(value = """
			SELECT DATE_FORMAT(s.created_at + INTERVAL 7 HOUR, '%Y-%m-%d') AS day,
			       CAST(SUM(s.status = 'DONE') AS SIGNED) AS done,
			       CAST(SUM(s.status = 'FAILED' AND COALESCE(s.error_code, '') <> 'QUOTA_EXCEEDED') AS SIGNED) AS failed
			FROM scan_requests s
			WHERE s.created_at >= :start AND s.created_at < :end AND s.user_id""" + LEARNER + """

			GROUP BY day""", nativeQuery = true)
	List<ScanDayRow> scanPerDay(@Param("start") Instant start, @Param("end") Instant end);

	/**
	 * Đếm số job lỗi do queue đầy và số user khác nhau gặp hết quota trong kỳ.
	 * Một user bấm scan nhiều lần sau khi hết quota vẫn chỉ được tính một lần ở quotaHit.
	 */
	@Query(value = """
			SELECT CAST(COALESCE(SUM(s.status = 'FAILED' AND s.error_code = 'AI_QUEUE_FULL'), 0) AS SIGNED) AS queueFull,
			       COUNT(DISTINCT CASE WHEN s.error_code = 'QUOTA_EXCEEDED' THEN s.user_id END) AS quotaHit
			FROM scan_requests s
			WHERE s.created_at >= :start AND s.created_at < :end AND s.user_id""" + LEARNER, nativeQuery = true)
	ScanRefusals scanRefusals(@Param("start") Instant start, @Param("end") Instant end);

	/** Nhóm job FAILED theo mã lỗi và sắp mã xuất hiện nhiều nhất trước. Bỏ mã hết quota khỏi thống kê lỗi nhận diện. */
	@Query(value = """
			SELECT s.error_code AS code, COUNT(*) AS count
			FROM scan_requests s
			WHERE s.status = 'FAILED' AND s.error_code <> 'QUOTA_EXCEEDED'
			  AND s.created_at >= :start AND s.created_at < :end AND s.user_id""" + LEARNER + """

			GROUP BY s.error_code
			ORDER BY count DESC""", nativeQuery = true)
	List<CodeCount> scanErrors(@Param("start") Instant start, @Param("end") Instant end);

	/**
	 * Chỉ lấy job DONE có đủ started_at và finished_at. Tính mili giây từ lúc worker bắt đầu đến lúc chốt job.
	 * ROW_NUMBER xếp các mẫu theo thời lượng. COUNT OVER cho tổng mẫu, rồi lấy vị trí làm tròn lên tại 50%, 95% và 99%.
	 * Ví dụ có thời lượng 100, 200, 900 ms thì vị trí p50 là 2 và p95 là 3.
	 * Các phân vị trả null khi không có mẫu hợp lệ.
	 */
	@Query(value = """
			SELECT MAX(CASE WHEN x.rn = CEIL(0.50 * x.cnt) THEN x.ms END) AS p50,
			       MAX(CASE WHEN x.rn = CEIL(0.95 * x.cnt) THEN x.ms END) AS p95,
			       MAX(CASE WHEN x.rn = CEIL(0.99 * x.cnt) THEN x.ms END) AS p99
			FROM (
			  SELECT TIMESTAMPDIFF(MICROSECOND, s.started_at, s.finished_at) DIV 1000 AS ms,
			         ROW_NUMBER() OVER (ORDER BY TIMESTAMPDIFF(MICROSECOND, s.started_at, s.finished_at)) AS rn,
			         COUNT(*) OVER () AS cnt
			  FROM scan_requests s
			  WHERE s.status = 'DONE' AND s.started_at IS NOT NULL AND s.finished_at IS NOT NULL
			    AND s.created_at >= :start AND s.created_at < :end AND s.user_id""" + LEARNER + """

			) x""", nativeQuery = true)
	Percentiles scanLatency(@Param("start") Instant start, @Param("end") Instant end);

	/**
	 * Bắt đầu từ detection có has_word = FALSE tại thời điểm scan. Hai điều kiện NOT EXISTS kiểm tra lại cả nhãn và từ chính trong từ điển hiện tại.
	 * Gom theo nhãn, đếm số job và số user khác nhau rồi lấy 20 nhãn xuất hiện trong nhiều job nhất.
	 */
	@Query(value = """
			SELECT d.label AS label, MAX(d.headword) AS headword,
			       COUNT(DISTINCT d.scan_request_id) AS scans, COUNT(DISTINCT d.user_id) AS learners,
			       DATE_FORMAT(MAX(d.created_at), '%Y-%m-%dT%H:%i:%sZ') AS lastSeen
			FROM scan_detections d
			WHERE d.has_word = FALSE AND d.created_at >= :start AND d.created_at < :end
			  AND NOT EXISTS (SELECT 1 FROM words w WHERE w.lang_code = 'en' AND w.word = d.label)
			  AND (d.headword IS NULL OR NOT EXISTS (SELECT 1 FROM words w WHERE w.lang_code = 'en' AND w.word = d.headword))
			  AND d.user_id""" + LEARNER + """

			GROUP BY d.label
			ORDER BY scans DESC, d.label
			LIMIT 20""", nativeQuery = true)
	List<UnmappedRow> unmappedLabels(@Param("start") Instant start, @Param("end") Instant end);

	/** Gom giao dịch theo ngày Việt Nam. coinIn cộng thưởng nhiệm vụ và huy hiệu, coinOut đổi dấu khoản trừ khi mua. */
	@Query(value = """
			SELECT DATE_FORMAT(ct.created_at + INTERVAL 7 HOUR, '%Y-%m-%d') AS day,
			       CAST(COALESCE(SUM(CASE WHEN ct.source_type IN ('MISSION_REWARD', 'BADGE_REWARD') THEN ct.amount END), 0)
			            AS SIGNED) AS coinIn,
			       CAST(COALESCE(SUM(CASE WHEN ct.source_type = 'SHOP_PURCHASE' THEN -ct.amount END), 0) AS SIGNED) AS coinOut
			FROM coin_transactions ct
			WHERE ct.created_at >= :start AND ct.created_at < :end AND ct.user_id""" + LEARNER + """

			GROUP BY day""", nativeQuery = true)
	List<CoinDayRow> coinPerDay(@Param("start") Instant start, @Param("end") Instant end);

	/** Lấy số dư trung bình của người học đã kích hoạt. Coi số dư trống là 0 và làm tròn kết quả thành số nguyên. */
	@Query(value = """
			SELECT CAST(COALESCE(ROUND(AVG(COALESCE(u.coin, 0))), 0) AS SIGNED)
			FROM users u WHERE u.activated = TRUE AND u.id""" + LEARNER, nativeQuery = true)
	Long avgBalance();

	/** Gom nhiệm vụ theo mã trong khoảng ngày. assigned là số lượt được giao, completed gồm cả lượt đã nhận thưởng. */
	@Query(value = """
			SELECT m.code AS code, COUNT(*) AS assigned,
			       CAST(SUM(m.status IN ('COMPLETED', 'CLAIMED')) AS SIGNED) AS completed
			FROM user_daily_missions m
			WHERE m.mission_date BETWEEN :from AND :to AND m.user_id""" + LEARNER + """

			GROUP BY m.code""", nativeQuery = true)
	List<MissionRow> missions(@Param("from") LocalDate from, @Param("to") LocalDate to);

	/**
	 * Đổi reference_id trong giao dịch mua thành ID vật phẩm rồi nối shop_items để nhóm theo mã sản phẩm.
	 * Đếm số giao dịch và sắp sản phẩm bán nhiều nhất trước.
	 */
	@Query(value = """
			SELECT si.code AS code, COUNT(*) AS count
			FROM coin_transactions ct JOIN shop_items si ON si.id = CAST(ct.reference_id AS UNSIGNED)
			WHERE ct.source_type = 'SHOP_PURCHASE' AND ct.created_at >= :start AND ct.created_at < :end
			  AND ct.user_id""" + LEARNER + """

			GROUP BY si.code
			ORDER BY count DESC, si.code""", nativeQuery = true)
	List<CodeCount> purchasesPerItem(@Param("start") Instant start, @Param("end") Instant end);

	// Số liệu phân tích theo kỳ.

	/**
	 * Nhóm lịch ôn theo ordinal trạng thái FSRS. mastered đếm thẻ REVIEW có stability từ 21 trở lên.
	 * due đếm thẻ đến hạn theo mốc UTC, trừ thẻ đang tạm ngừng.
	 */
	@Query(value = """
			SELECT f.state AS state, COUNT(*) AS total,
			       CAST(SUM(f.state = 2 AND f.stability >= 21) AS SIGNED) AS mastered,
			       CAST(SUM(f.state <> 4 AND f.due <= :nowUtc) AS SIGNED) AS due
			FROM fsrs_records f
			WHERE f.user_id""" + LEARNER + """

			GROUP BY f.state""", nativeQuery = true)
	List<StateCount> cardStates(@Param("nowUtc") LocalDateTime nowUtc);

	/**
	 * Đếm thẻ trong bộ từ cá nhân mà chủ bộ chưa có fsrs_records cho chính thẻ đó.
	 * NOT EXISTS kiểm tra đồng thời owner_id và topic_item_id.
	 */
	@Query(value = """
			SELECT COUNT(*)
			FROM topic_items ti
			JOIN topics t ON t.id = ti.topic_id
			JOIN collections c ON c.id = t.collection_id
			WHERE c.type = 'USER'
			  AND NOT EXISTS (SELECT 1 FROM fsrs_records f WHERE f.user_id = c.owner_id AND f.topic_item_id = ti.id)
			  AND c.owner_id""" + LEARNER, nativeQuery = true)
	Long countOwnWordsNeverReviewed();

	/** Đếm các sự kiện hoàn thành ôn thẻ theo ngày học. Nguồn là nhật ký hoạt động, không phải số bản ghi lịch ôn hiện tại. */
	@Query(value = """
			SELECT DATE_FORMAT(e.learning_date, '%Y-%m-%d') AS day, COUNT(*) AS count
			FROM learning_events e
			WHERE e.event_type = 'SRS_REVIEW_COMPLETED' AND e.learning_date BETWEEN :from AND :to
			  AND e.user_id""" + LEARNER + """

			GROUP BY e.learning_date""", nativeQuery = true)
	List<DayCount> reviewsPerDay(@Param("from") LocalDate from, @Param("to") LocalDate to);

	/**
	 * Truy vấn con lấy rating và reviewNumber từ metadata JSON của sự kiện ôn.
	 * Lượt đầu có rating tính vào firstReviews. Từ lượt hai, đếm theo AGAIN, HARD, GOOD và EASY.
	 * Ví dụ GOOD ở reviewNumber 1 tăng firstReviews. GOOD ở reviewNumber 2 tăng good.
	 * Sự kiện thiếu rating hoặc reviewNumber tính vào unrated để vẫn thấy dữ liệu từ phiên bản cũ.
	 */
	@Query(value = """
			SELECT DATE_FORMAT(x.learning_date, '%Y-%m-%d') AS day,
			       CAST(SUM(x.rating = 'AGAIN' AND x.n > 1) AS SIGNED) AS again,
			       CAST(SUM(x.rating = 'HARD' AND x.n > 1) AS SIGNED) AS hard,
			       CAST(SUM(x.rating = 'GOOD' AND x.n > 1) AS SIGNED) AS good,
			       CAST(SUM(x.rating = 'EASY' AND x.n > 1) AS SIGNED) AS easy,
			       CAST(SUM(x.rating IS NOT NULL AND x.n = 1) AS SIGNED) AS firstReviews,
			       CAST(SUM(x.rating IS NULL OR x.n IS NULL) AS SIGNED) AS unrated
			FROM (SELECT e.learning_date,
			             JSON_UNQUOTE(JSON_EXTRACT(e.metadata, '$.rating')) AS rating,
			             CAST(JSON_UNQUOTE(JSON_EXTRACT(e.metadata, '$.reviewNumber')) AS SIGNED) AS n
			      FROM learning_events e
			      WHERE e.event_type = 'SRS_REVIEW_COMPLETED' AND e.learning_date BETWEEN :from AND :to
			        AND e.user_id""" + LEARNER + """
			) x
			GROUP BY x.learning_date""", nativeQuery = true)
	List<RatingDayRow> ratingsPerDay(@Param("from") LocalDate from, @Param("to") LocalDate to);

	/**
	 * Đọc rating từ metadata, giữ các lượt từ lần ôn thứ hai và bốn mức hợp lệ.
	 * Gom theo user để service tính tỷ lệ nhớ cho từng người. HARD, GOOD và EASY đều tính là nhớ, chỉ AGAIN tính là quên.
	 */
	@Query(value = """
			SELECT x.user_id AS userId, COUNT(*) AS rated, CAST(SUM(x.rating <> 'AGAIN') AS SIGNED) AS recalled
			FROM (SELECT e.user_id,
			             JSON_UNQUOTE(JSON_EXTRACT(e.metadata, '$.rating')) AS rating,
			             CAST(JSON_UNQUOTE(JSON_EXTRACT(e.metadata, '$.reviewNumber')) AS SIGNED) AS n
			      FROM learning_events e
			      WHERE e.event_type = 'SRS_REVIEW_COMPLETED' AND e.learning_date BETWEEN :from AND :to
			        AND e.user_id""" + LEARNER + """
			) x
			WHERE x.n > 1 AND x.rating IN ('AGAIN', 'HARD', 'GOOD', 'EASY')
			GROUP BY x.user_id
			ORDER BY x.user_id""", nativeQuery = true)
	List<LearnerRecallRow> recallPerLearner(@Param("from") LocalDate from, @Param("to") LocalDate to);

	/** Đếm thẻ thêm vào bộ từ cá nhân theo ngày tạo giờ Việt Nam. Xác định người học theo chủ bộ từ. */
	@Query(value = """
			SELECT DATE_FORMAT(ti.created_at + INTERVAL 7 HOUR, '%Y-%m-%d') AS day, COUNT(*) AS count
			FROM topic_items ti
			JOIN topics t ON t.id = ti.topic_id
			JOIN collections c ON c.id = t.collection_id
			WHERE c.type = 'USER' AND ti.created_at >= :start AND ti.created_at < :end AND c.owner_id""" + LEARNER + """

			GROUP BY day""", nativeQuery = true)
	List<DayCount> newWordsPerDay(@Param("start") Instant start, @Param("end") Instant end);

	/** Gom quiz COMPLETED theo ngày hoàn thành. answers cộng số đúng và sai, correct chỉ cộng số đúng. */
	@Query(value = """
			SELECT DATE_FORMAT(q.completed_at + INTERVAL 7 HOUR, '%Y-%m-%d') AS day,
			       CAST(SUM(COALESCE(q.correct_count, 0) + COALESCE(q.incorrect_count, 0)) AS SIGNED) AS answers,
			       CAST(SUM(COALESCE(q.correct_count, 0)) AS SIGNED) AS correct
			FROM quizzes q
			WHERE q.status = 'COMPLETED' AND q.completed_at >= :start AND q.completed_at < :end
			  AND q.user_id""" + LEARNER + """

			GROUP BY day""", nativeQuery = true)
	List<QuizDayRow> quizPerDay(@Param("start") Instant start, @Param("end") Instant end);

	/** Đếm người khác nhau có ít nhất một câu đúng hoặc sai trong quiz hoàn thành trong kỳ. */
	@Query(value = """
			SELECT COUNT(DISTINCT q.user_id) FROM quizzes q
			WHERE q.status = 'COMPLETED' AND q.completed_at >= :start AND q.completed_at < :end
			  AND COALESCE(q.correct_count, 0) + COALESCE(q.incorrect_count, 0) > 0 AND q.user_id""" + LEARNER,
			nativeQuery = true)
	Long countQuizLearners(@Param("start") Instant start, @Param("end") Instant end);

	/**
	 * Đếm kết quả của những phiên tạo trong kỳ. Xếp IN_PROGRESS quá mốc stale vào expired dù chưa ghi EXPIRED xuống DB.
	 * Phiên IN_PROGRESS còn trong hạn được tính riêng.
	 */
	@Query(value = """
			SELECT CAST(COALESCE(SUM(q.status = 'COMPLETED'), 0) AS SIGNED) AS completed,
			       CAST(COALESCE(SUM(q.status = 'CANCELLED'), 0) AS SIGNED) AS cancelled,
			       CAST(COALESCE(SUM(q.status = 'EXPIRED' OR (q.status = 'IN_PROGRESS' AND q.created_at < :stale)), 0)
			            AS SIGNED) AS expired,
			       CAST(COALESCE(SUM(q.status = 'IN_PROGRESS' AND q.created_at >= :stale), 0) AS SIGNED) AS inProgress
			FROM quizzes q
			WHERE q.created_at >= :start AND q.created_at < :end AND q.user_id""" + LEARNER, nativeQuery = true)
	QuizSessionsRow quizSessions(@Param("start") Instant start, @Param("end") Instant end,
			@Param("stale") Instant stale);

	/**
	 * Nối câu đã chấm với quiz hoàn thành và thẻ nguồn của topic hệ thống.
	 * Nhóm theo bộ từ, topic và cha trực tiếp. Với topic gốc, rootId và rootName dùng chính topic đó.
	 * Trả số câu, số câu đúng và số người khác nhau để so độ chính xác giữa các topic.
	 */
	@Query(value = """
			SELECT c.id AS collectionId, COALESCE(p.id, t.id) AS rootId, COALESCE(p.name, t.name) AS rootName,
			       t.id AS topicId, t.name AS name,
			       COUNT(*) AS answers, CAST(SUM(qq.outcome = 'CORRECT') AS SIGNED) AS correct,
			       COUNT(DISTINCT q.user_id) AS learners
			FROM quiz_questions qq
			JOIN quizzes q ON q.id = qq.quiz_id
			JOIN topic_items ti ON ti.id = qq.topic_item_id
			JOIN topics t ON t.id = ti.topic_id
			LEFT JOIN topics p ON p.id = t.parent_id
			JOIN collections c ON c.id = t.collection_id
			WHERE q.status = 'COMPLETED' AND q.completed_at >= :start AND q.completed_at < :end
			  AND qq.outcome IN ('CORRECT', 'INCORRECT') AND c.type = 'SYSTEM' AND q.user_id""" + LEARNER + """

			GROUP BY c.id, p.id, p.name, t.id, t.name""", nativeQuery = true)
	List<TopicRow> topicAccuracy(@Param("start") Instant start, @Param("end") Instant end);

	/**
	 * Truy vấn con gom số câu đúng sai theo thẻ hệ thống và giữ thẻ từng bị trả lời sai.
	 * Xếp tối đa 30 thẻ theo cận dưới Wilson 95% của tỷ lệ sai để mẫu ít không dễ đẩy thẻ lên đầu.
	 * Service lọc tiếp thẻ thiếu từ chính và chọn nhóm hiển thị.
	 */
	@Query(value = """
			SELECT * FROM (
			  SELECT qq.topic_item_id AS itemId, c.id AS collectionId, COALESCE(t.parent_id, t.id) AS rootId,
			         t.id AS topicId, t.name AS topicName,
			         COUNT(*) AS answers, CAST(SUM(qq.outcome = 'INCORRECT') AS SIGNED) AS wrong,
			         COUNT(DISTINCT q.user_id) AS learners
			  FROM quiz_questions qq
			  JOIN quizzes q ON q.id = qq.quiz_id
			  JOIN topic_items ti ON ti.id = qq.topic_item_id
			  JOIN topics t ON t.id = ti.topic_id
			  JOIN collections c ON c.id = t.collection_id
			  WHERE q.status = 'COMPLETED' AND q.completed_at >= :start AND q.completed_at < :end
			    AND qq.outcome IN ('CORRECT', 'INCORRECT') AND c.type = 'SYSTEM' AND q.user_id""" + LEARNER + """

			  GROUP BY qq.topic_item_id, c.id, t.parent_id, t.id, t.name
			  HAVING wrong > 0) h
			ORDER BY (h.wrong / h.answers + 1.9208 / h.answers
			          - 1.96 * SQRT(h.wrong * (h.answers - h.wrong) / POW(h.answers, 3) + 0.9604 / POW(h.answers, 2)))
			         / (1 + 3.8416 / h.answers) DESC, h.wrong DESC, h.itemId
			LIMIT 30""", nativeQuery = true)
	List<HardRow> hardItems(@Param("start") Instant start, @Param("end") Instant end);

	/** Cộng số lần quên trong fsrs_records theo thẻ. Chỉ gọi với danh sách itemIds có phần tử. */
	@Query(value = """
			SELECT f.topic_item_id AS itemId, CAST(SUM(f.lapses) AS SIGNED) AS lapses
			FROM fsrs_records f
			WHERE f.topic_item_id IN (:itemIds) AND f.user_id""" + LEARNER + """

			GROUP BY f.topic_item_id""", nativeQuery = true)
	List<ItemLapses> lapses(@Param("itemIds") Collection<Long> itemIds);

	/**
	 * Lấy ngày đăng ký theo giờ Việt Nam, chia khoảng cách từ thứ Hai đầu kỳ cho bảy để xác định nhóm.
	 * Đếm số tài khoản đã kích hoạt trong mỗi nhóm làm mẫu số giữ chân.
	 */
	@Query(value = """
			SELECT CAST(FLOOR(DATEDIFF(DATE(u.created_at + INTERVAL 7 HOUR), :firstMonday) / 7) AS SIGNED) AS cohort,
			       COUNT(*) AS count
			FROM users u
			WHERE u.activated = TRUE AND u.created_at >= :firstMondayStart AND u.id""" + LEARNER + """

			GROUP BY cohort""", nativeQuery = true)
	List<CohortSize> cohortSizes(@Param("firstMonday") LocalDate firstMonday,
			@Param("firstMondayStart") Instant firstMondayStart);

	/**
	 * Nối người đăng ký với learning_events. Tính riêng tuần đăng ký và tuần có hoạt động từ cùng mốc thứ Hai đầu kỳ.
	 * Mỗi user chỉ được đếm một lần trong từng ô nhóm đăng ký và tuần hoạt động.
	 */
	@Query(value = """
			SELECT CAST(FLOOR(DATEDIFF(DATE(u.created_at + INTERVAL 7 HOUR), :firstMonday) / 7) AS SIGNED) AS cohort,
			       CAST(FLOOR(DATEDIFF(e.learning_date, :firstMonday) / 7) AS SIGNED) AS week,
			       COUNT(DISTINCT u.id) AS learners
			FROM users u
			JOIN learning_events e ON e.user_id = u.id
			WHERE u.activated = TRUE AND u.created_at >= :firstMondayStart AND e.learning_date >= :firstMonday
			  AND u.id""" + LEARNER + """

			GROUP BY cohort, week""", nativeQuery = true)
	List<CohortActive> cohortActivity(@Param("firstMonday") LocalDate firstMonday,
			@Param("firstMondayStart") Instant firstMondayStart);

	/** Đếm người theo độ dài chuỗi học kỷ lục. Gộp mọi chuỗi từ 30 ngày trở lên vào nhóm 30. */
	@Query(value = """
			SELECT CAST(LEAST(u.longest_streak_days, 30) AS SIGNED) AS days, COUNT(*) AS count
			FROM users u
			WHERE u.activated = TRUE AND u.longest_streak_days >= 1 AND u.id""" + LEARNER + """

			GROUP BY days""", nativeQuery = true)
	List<StreakRow> longestStreaks();

	/**
	 * Truy vấn con lấy ngày học gần nhất, ngày đã dùng Streak Freeze gần nhất và tổng số lượt giữ còn trong kho.
	 * covered là ngày xa nhất đã học hoặc đã giữ. Chuỗi còn hiệu lực nếu phủ đến hôm qua, hoặc dài hơn một ngày và đủ lượt bù toàn bộ ngày thiếu.
	 * Gom kết quả theo độ dài chuỗi đang lưu, tối đa hiển thị nhóm 30 ngày trở lên.
	 */
	@Query(value = """
			SELECT CAST(LEAST(x.streak_days, 30) AS SIGNED) AS days, COUNT(*) AS count
			FROM (SELECT u.streak_days,
			             GREATEST(DATE(u.last_studied_at + INTERVAL 7 HOUR),
			                      COALESCE(f.last_frozen, DATE(u.last_studied_at + INTERVAL 7 HOUR))) AS covered,
			             COALESCE(h.held, 0) AS held
			      FROM users u
			      LEFT JOIN (SELECT user_id, MAX(frozen_date) AS last_frozen FROM streak_freeze_days GROUP BY user_id) f
			        ON f.user_id = u.id
			      LEFT JOIN (SELECT user_id, SUM(quantity) AS held FROM user_items WHERE item_type = 'STREAK_FREEZE'
			                 GROUP BY user_id) h ON h.user_id = u.id
			      WHERE u.activated = TRUE AND u.last_studied_at IS NOT NULL AND u.streak_days >= 1 AND u.id""" + LEARNER + """
			) x
			WHERE x.covered >= :yesterday OR (x.streak_days > 1 AND DATEDIFF(:today, x.covered) - 1 <= x.held)
			GROUP BY days""", nativeQuery = true)
	List<StreakRow> currentStreaks(@Param("today") LocalDate today, @Param("yesterday") LocalDate yesterday);

	/** Đếm ngày đã ghi dùng Streak Freeze và số người sử dụng trong kỳ. Chưa tính lượt giữ chưa quyết toán. */
	@Query(value = """
			SELECT COUNT(*) AS days, COUNT(DISTINCT f.user_id) AS learners
			FROM streak_freeze_days f
			WHERE f.frozen_date BETWEEN :from AND :to AND f.user_id""" + LEARNER, nativeQuery = true)
	FreezeRow freezeDays(@Param("from") LocalDate from, @Param("to") LocalDate to);

	/** Dùng các mốc thời điểm do service truyền để phân nhóm người học còn chuỗi từ ba ngày chưa học hôm nay, lâu chưa học, chưa từng học và chờ xác minh email. */
	@Query(value = """
			SELECT CAST(COALESCE(SUM(u.activated = TRUE AND u.streak_days >= 3
			         AND u.last_studied_at >= :yesterdayStart AND u.last_studied_at < :todayStart), 0) AS SIGNED) AS streakAtRisk,
			       CAST(COALESCE(SUM(u.activated = TRUE
			         AND u.last_studied_at >= :idleFrom AND u.last_studied_at < :idleTo), 0) AS SIGNED) AS idle,
			       CAST(COALESCE(SUM(u.activated = TRUE AND u.last_studied_at IS NULL), 0) AS SIGNED) AS neverStudied,
			       CAST(COALESCE(SUM(u.activated = FALSE), 0) AS SIGNED) AS pendingEmail
			FROM users u
			WHERE u.id""" + LEARNER, nativeQuery = true)
	SegmentRow segments(@Param("yesterdayStart") Instant yesterdayStart, @Param("todayStart") Instant todayStart,
			@Param("idleFrom") Instant idleFrom, @Param("idleTo") Instant idleTo);

	/**
	 * Lấy ID nhiệm vụ từ phần sau dấu hai chấm đầu tiên của event_key rồi nối với nhiệm vụ của user.
	 * Gom theo mã nhiệm vụ, giữ tổng coin dương và sắp từ mức thưởng cao xuống thấp.
	 */
	@Query(value = """
			SELECT m.code AS code, CAST(SUM(ct.amount) AS SIGNED) AS coin
			FROM coin_transactions ct
			JOIN user_daily_missions m
			  ON m.id = CAST(SUBSTRING_INDEX(SUBSTRING_INDEX(ct.event_key, ':', 2), ':', -1) AS UNSIGNED)
			WHERE ct.source_type = 'MISSION_REWARD' AND ct.created_at >= :start AND ct.created_at < :end
			  AND ct.user_id""" + LEARNER + """

			GROUP BY m.code
			HAVING coin > 0
			ORDER BY coin DESC, m.code""", nativeQuery = true)
	List<CodeCoin> coinInByMission(@Param("start") Instant start, @Param("end") Instant end);

	/** Cộng số coin được trao từ các giao dịch BADGE_REWARD trong kỳ. Trả 0 khi không có giao dịch. */
	@Query(value = """
			SELECT CAST(COALESCE(SUM(ct.amount), 0) AS SIGNED)
			FROM coin_transactions ct
			WHERE ct.source_type = 'BADGE_REWARD' AND ct.created_at >= :start AND ct.created_at < :end
			  AND ct.user_id""" + LEARNER, nativeQuery = true)
	Long coinInByBadges(@Param("start") Instant start, @Param("end") Instant end);

	/** Cộng số coin tăng hoặc giảm từ giao dịch ADMIN_ADJUSTMENT trong kỳ. */
	@Query(value = """
			SELECT CAST(COALESCE(SUM(ct.amount), 0) AS SIGNED)
			FROM coin_transactions ct
			WHERE ct.source_type = 'ADMIN_ADJUSTMENT' AND ct.created_at >= :start AND ct.created_at < :end
			  AND ct.user_id""" + LEARNER, nativeQuery = true)
	Long adjustments(@Param("start") Instant start, @Param("end") Instant end);

	/**
	 * Nối giao dịch mua với vật phẩm qua reference_id. Lấy cả kỳ trước và kỳ hiện tại trong cùng truy vấn rồi tách bằng mốc start.
	 * Trả số lượt mua hai kỳ và số coin đã chi trong kỳ hiện tại cho từng mã vật phẩm.
	 */
	@Query(value = """
			SELECT si.code AS code,
			       CAST(SUM(ct.created_at >= :start) AS SIGNED) AS purchases,
			       CAST(COALESCE(SUM(CASE WHEN ct.created_at >= :start THEN -ct.amount END), 0) AS SIGNED) AS coin,
			       CAST(SUM(ct.created_at < :start) AS SIGNED) AS prevPurchases
			FROM coin_transactions ct
			JOIN shop_items si ON si.id = CAST(ct.reference_id AS UNSIGNED)
			WHERE ct.source_type = 'SHOP_PURCHASE' AND ct.created_at >= :prevStart AND ct.created_at < :end
			  AND ct.user_id""" + LEARNER + """

			GROUP BY si.code""", nativeQuery = true)
	List<SalesRow> sales(@Param("prevStart") Instant prevStart, @Param("start") Instant start,
			@Param("end") Instant end);

	/** Cộng số dư hiện có của người học đã kích hoạt. Đây là số dư tại lúc truy vấn, độc lập với kỳ báo cáo. */
	@Query(value = """
			SELECT CAST(COALESCE(SUM(COALESCE(u.coin, 0)), 0) AS SIGNED)
			FROM users u WHERE u.activated = TRUE AND u.id""" + LEARNER, nativeQuery = true)
	Long circulation();

	/**
	 * Trong các job DONE được tạo trong kỳ, lấy modelVersion của job hoàn thành gần nhất có thông tin phiên bản.
	 * Chỉ số vận hành này tính trên toàn hệ thống.
	 */
	@Query(value = """
			SELECT s.model_version FROM scan_requests s
			WHERE s.status = 'DONE' AND s.model_version IS NOT NULL AND s.created_at >= :start AND s.created_at < :end
			ORDER BY s.finished_at DESC
			LIMIT 1""", nativeQuery = true)
	String latestModel(@Param("start") Instant start, @Param("end") Instant end);

	/**
	 * Đếm job được gửi, rồi đếm các job DONE, có nhãn, có nhãn khớp từ điển và có thẻ lưu từ job đó.
	 * Hai phép EXISTS chỉ đánh dấu một lần cho mỗi job dù có nhiều nhãn hoặc nhiều thẻ.
	 * Loại lượt bị từ chối vì hết quota. Các cột là chỉ số song song trên cùng tập job.
	 */
	@Query(value = """
			SELECT COUNT(*) AS submitted,
			       CAST(COALESCE(SUM(s.status = 'DONE'), 0) AS SIGNED) AS done,
			       CAST(COALESCE(SUM(s.status = 'DONE' AND s.detection_count > 0), 0) AS SIGNED) AS withLabels,
			       CAST(COALESCE(SUM(s.status = 'DONE' AND EXISTS (SELECT 1 FROM scan_detections d
			            WHERE d.scan_request_id = s.id AND d.has_word = TRUE)), 0) AS SIGNED) AS withWord,
			       CAST(COALESCE(SUM(s.status = 'DONE' AND EXISTS (SELECT 1 FROM topic_items ti
			            WHERE ti.source_scan_id = s.id)), 0) AS SIGNED) AS saved
			FROM scan_requests s
			WHERE COALESCE(s.error_code, '') <> 'QUOTA_EXCEEDED'
			  AND s.created_at >= :start AND s.created_at < :end AND s.user_id""" + LEARNER, nativeQuery = true)
	FunnelRow funnel(@Param("start") Instant start, @Param("end") Instant end);

	/** Kiểm tra toàn hệ thống đã có ít nhất một thẻ mang source_scan_id chưa. Service dùng cờ này để biết có thể hiển thị số liệu lưu từ sau scan. */
	@Query(value = "SELECT EXISTS (SELECT 1 FROM topic_items ti WHERE ti.source_scan_id IS NOT NULL)",
			nativeQuery = true)
	Long savedSourceLive();

	/** Nhóm từng dòng detection theo độ tin cậy do AI trả về. Một job có nhiều nhãn góp nhiều dòng. */
	@Query(value = """
			SELECT d.reliability AS code, COUNT(*) AS count
			FROM scan_detections d
			WHERE d.created_at >= :start AND d.created_at < :end AND d.user_id""" + LEARNER + """

			GROUP BY d.reliability""", nativeQuery = true)
	List<CodeCount> labelsByReliability(@Param("start") Instant start, @Param("end") Instant end);

	/** Đếm user khác nhau có bản ghi QUOTA_EXCEEDED trong kỳ, kể cả khi đã gọi lại nhiều lần. */
	@Query(value = """
			SELECT COUNT(DISTINCT s.user_id) FROM scan_requests s
			WHERE s.error_code = 'QUOTA_EXCEEDED' AND s.created_at >= :start AND s.created_at < :end
			  AND s.user_id""" + LEARNER, nativeQuery = true)
	Long quotaHitLearners(@Param("start") Instant start, @Param("end") Instant end);

	interface StateCount {
		Integer getState();

		Long getTotal();

		Long getMastered();

		Long getDue();
	}

	interface QuizDayRow {
		String getDay();

		Long getAnswers();

		Long getCorrect();
	}

	interface RatingDayRow {
		String getDay();

		Long getAgain();

		Long getHard();

		Long getGood();

		Long getEasy();

		Long getFirstReviews();

		Long getUnrated();
	}

	interface LearnerRecallRow {
		Long getUserId();

		Long getRated();

		Long getRecalled();
	}

	interface QuizSessionsRow {
		Long getCompleted();

		Long getCancelled();

		Long getExpired();

		Long getInProgress();
	}

	interface TopicRow {
		Long getCollectionId();

		Long getRootId();

		String getRootName();

		Long getTopicId();

		String getName();

		Long getAnswers();

		Long getCorrect();

		Long getLearners();
	}

	interface HardRow {
		Long getItemId();

		Long getCollectionId();

		Long getRootId();

		Long getTopicId();

		String getTopicName();

		Long getAnswers();

		Long getWrong();

		Long getLearners();
	}

	interface ItemLapses {
		Long getItemId();

		Long getLapses();
	}

	interface CohortSize {
		Integer getCohort();

		Long getCount();
	}

	interface CohortActive {
		Integer getCohort();

		Integer getWeek();

		Long getLearners();
	}

	interface StreakRow {
		Integer getDays();

		Long getCount();
	}

	interface FreezeRow {
		Long getDays();

		Long getLearners();
	}

	interface SegmentRow {
		Long getStreakAtRisk();

		Long getIdle();

		Long getNeverStudied();

		Long getPendingEmail();
	}

	interface CodeCoin {
		String getCode();

		Long getCoin();
	}

	interface SalesRow {
		String getCode();

		Long getPurchases();

		Long getCoin();

		Long getPrevPurchases();
	}

	interface FunnelRow {
		Long getSubmitted();

		Long getDone();

		Long getWithLabels();

		Long getWithWord();

		Long getSaved();
	}

	interface DayCount {
		String getDay();

		Long getCount();
	}

	interface CodeCount {
		String getCode();

		Long getCount();
	}

	interface TodayRow {
		Long getNewWords();

		Long getReviews();

		Long getQuizzes();

		Long getMissionsCompleted();

		Long getFullSets();
	}

	interface ScanDayRow {
		String getDay();

		Long getDone();

		Long getFailed();
	}

	interface ScanRefusals {
		Long getQueueFull();

		Long getQuotaHit();
	}

	interface Percentiles {
		Long getP50();

		Long getP95();

		Long getP99();
	}

	interface UnmappedRow {
		String getLabel();

		String getHeadword();

		Long getScans();

		Long getLearners();

		String getLastSeen();
	}

	interface CoinDayRow {
		String getDay();

		Long getCoinIn();

		Long getCoinOut();
	}

	interface MissionRow {
		String getCode();

		Long getAssigned();

		Long getCompleted();
	}
}
