package vn.ptit.snapvocab.leaderboard.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import vn.ptit.snapvocab.xp.domain.ExperienceLog;

/** Các truy vấn tính điểm, người đủ điều kiện và hồ sơ hiển thị trên bảng xếp hạng. */
public interface LeaderboardRepository extends Repository<ExperienceLog, String> {

	/**
	 * Truy vấn con cộng XP theo user trong khoảng tuần và nguồn được phép, tách XP ôn, quiz và booster để admin xem.
	 * TIMESTAMPDIFF gom các ngày tính từ đầu tuần giờ Việt Nam. MAX(created_at) là thời điểm có giao dịch XP cuối trong kỳ, dùng khi xếp đồng điểm.
	 * Chỉ giữ user đã kích hoạt, chưa bị khóa và không có quyền admin.
	 */
	@Query(nativeQuery = true, value = """
			SELECT x.user_id                                                        AS userId,
			       x.score                                                          AS score,
			       TIMESTAMPDIFF(MICROSECOND, '1970-01-01 00:00:00', x.reached_at)  AS reachedAtMicros,
			       x.review_xp                                                      AS reviewXp,
			       x.quiz_xp                                                        AS quizXp,
			       x.bonus_xp                                                       AS bonusXp,
			       x.events                                                         AS events,
			       x.active_days                                                    AS activeDays,
			       x.review_days                                                    AS reviewDays
			FROM (
			    SELECT el.user_id,
			           CAST(SUM(el.amount) AS SIGNED)                                                               AS score,
			           MAX(el.created_at)                                                                           AS reached_at,
			           CAST(SUM(CASE WHEN el.source_type = 'FLASHCARD_REVIEW' THEN el.amount ELSE 0 END) AS SIGNED) AS review_xp,
			           CAST(SUM(CASE WHEN el.source_type = 'QUIZ' THEN el.amount ELSE 0 END) AS SIGNED)             AS quiz_xp,
			           CAST(SUM(el.bonus_amount) AS SIGNED)                                                         AS bonus_xp,
			           COUNT(*)                                                                                     AS events,
			           COUNT(DISTINCT TIMESTAMPDIFF(DAY, :start, el.created_at))                                    AS active_days,
			           COUNT(DISTINCT CASE WHEN el.source_type = 'FLASHCARD_REVIEW'
			                          THEN TIMESTAMPDIFF(DAY, :start, el.created_at) END)                           AS review_days
			    FROM experience_logs el
			    WHERE el.created_at >= :start AND el.created_at < :end
			      AND el.source_type IN (:sources)
			    GROUP BY el.user_id
			) x
			JOIN users u ON u.id = x.user_id
			WHERE u.activated = TRUE
			  AND u.banned_at IS NULL
			  AND u.id NOT IN (SELECT ua.user_id FROM user_authorities ua WHERE ua.authority_name = 'ROLE_ADMIN')
			""")
	List<ScoreRow> weeklyScores(@Param("start") Instant start, @Param("end") Instant end,
			@Param("sources") Collection<String> sources);

	/**
	 * Gom XP theo cặp user và giờ tính từ đầu kỳ, rồi lấy tổng lớn nhất trong một giờ của mỗi user.
	 * Dùng cho tín hiệu quản trị về mức tập trung XP trong một khung giờ.
	 */
	@Query(nativeQuery = true, value = """
			SELECT h.user_id AS userId, MAX(h.xp) AS peakHourXp
			FROM (
			    SELECT el.user_id, CAST(SUM(el.amount) AS SIGNED) AS xp
			    FROM experience_logs el
			    WHERE el.created_at >= :start AND el.created_at < :end
			      AND el.source_type IN (:sources)
			    GROUP BY el.user_id, TIMESTAMPDIFF(HOUR, :start, el.created_at)
			) h
			GROUP BY h.user_id
			""")
	List<PeakRow> peakHourXp(@Param("start") Instant start, @Param("end") Instant end,
			@Param("sources") Collection<String> sources);

	/** Đếm mọi user đủ điều kiện xếp hạng dù tuần này chưa có XP. Đây là mẫu số khi tính tỷ lệ tham gia. */
	@Query(nativeQuery = true, value = """
			SELECT COUNT(*) FROM users u
			WHERE u.activated = TRUE
			  AND u.banned_at IS NULL
			  AND u.id NOT IN (SELECT ua.user_id FROM user_authorities ua WHERE ua.authority_name = 'ROLE_ADMIN')
			""")
	long countEligibleLearners();

	/**
	 * Lấy thông tin hiển thị theo lô ID khi dựng bảng. LEFT JOIN giữ user chưa trang bị khung avatar.
	 * Truy vấn con tìm cấp cao nhất user đã đạt theo ngưỡng XP.
	 */
	@Query(nativeQuery = true, value = """
			SELECT u.id AS id, u.first_name AS firstName, u.last_name AS lastName, u.email AS email,
			       u.avatar_url AS avatarKey, si.frame_asset_key AS frameKey,
			       (SELECT MAX(l.level_number) FROM levels l WHERE l.required_exp <= u.exp) AS level
			FROM users u
			LEFT JOIN user_items ui ON ui.user_id = u.id AND ui.equipped_slot = 'AVATAR_FRAME'
			LEFT JOIN shop_items si ON si.id = ui.shop_item_id
			WHERE u.id IN (:ids)
			""")
	List<ProfileRow> profiles(@Param("ids") Collection<Long> ids);

	interface ScoreRow {
		Long getUserId();

		Long getScore();

		Long getReachedAtMicros();

		Long getReviewXp();

		Long getQuizXp();

		Long getBonusXp();

		Long getEvents();

		Long getActiveDays();

		/** Số ngày Việt Nam có XP ôn thẻ, dùng làm mẫu số kiểm tra mức tích lũy XP ôn. */
		Long getReviewDays();
	}

	interface PeakRow {
		Long getUserId();

		Long getPeakHourXp();
	}

	interface ProfileRow {
		Long getId();

		String getFirstName();

		String getLastName();

		String getEmail();

		String getAvatarKey();

		String getFrameKey();

		/** Cấp cao nhất đạt theo tổng XP, rỗng nếu chưa có cấp phù hợp. */
		Integer getLevel();
	}
}
