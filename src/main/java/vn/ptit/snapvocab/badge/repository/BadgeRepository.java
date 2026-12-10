package vn.ptit.snapvocab.badge.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.badge.domain.Badge;

@Repository
public interface BadgeRepository extends JpaRepository<Badge, Long> {

	Optional<Badge> findByCode(String code);

	List<Badge> findAllByOrderBySortOrderAscIdAsc();

	// Các truy vấn ước lượng số người đủ điều kiện theo cùng cách tính chỉ số của BadgeService.

	String NOT_YET_EARNED = "u.activated = true AND NOT EXISTS "
			+ "(SELECT 1 FROM UserBadge ub WHERE ub.user = u AND ub.badge.id = :badgeId) AND ";

	@Query("SELECT COUNT(u) FROM User u WHERE " + NOT_YET_EARNED + "u.longestStreakDays >= :threshold")
	long countRefillLongestStreak(@Param("badgeId") Long badgeId, @Param("threshold") int threshold);

	/** Đếm quiz hoàn thành theo điều kiện giống phương thức tương ứng ở QuizRepository. */
	@Query("SELECT COUNT(u) FROM User u WHERE " + NOT_YET_EARNED
			+ "(SELECT COUNT(q) FROM Quiz q WHERE q.user = u "
			+ "AND q.status = vn.ptit.snapvocab.quiz.domain.enumeration.QuizStatus.COMPLETED) >= :threshold")
	long countRefillQuizCompleted(@Param("badgeId") Long badgeId, @Param("threshold") long threshold);

	/** Đếm quiz đạt điểm tối đa theo cùng điều kiện của QuizRepository. */
	@Query("SELECT COUNT(u) FROM User u WHERE " + NOT_YET_EARNED
			+ "(SELECT COUNT(q) FROM Quiz q WHERE q.user = u "
			+ "AND q.status = vn.ptit.snapvocab.quiz.domain.enumeration.QuizStatus.COMPLETED "
			+ "AND q.correctCount = q.totalUnits) >= :threshold")
	long countRefillPerfectQuiz(@Param("badgeId") Long badgeId, @Param("threshold") long threshold);

	/** Dùng cùng bảng ghi nhận từ của user như UserBadgeWordCreditRepository. */
	@Query("SELECT COUNT(u) FROM User u WHERE " + NOT_YET_EARNED
			+ "(SELECT COUNT(c) FROM UserBadgeWordCredit c WHERE c.user = u) >= :threshold")
	long countRefillDistinctWords(@Param("badgeId") Long badgeId, @Param("threshold") long threshold);

	/** Đếm lượt phát âm đạt theo cùng điều kiện của UserPronunciationAttemptRepository. */
	@Query("SELECT COUNT(u) FROM User u WHERE " + NOT_YET_EARNED
			+ "(SELECT COUNT(a) FROM UserPronunciationAttempt a WHERE a.user = u "
			+ "AND a.accuracyScore >= 75.0) >= :threshold")
	long countRefillPronunciation(@Param("badgeId") Long badgeId, @Param("threshold") long threshold);
}
