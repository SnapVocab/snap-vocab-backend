package vn.ptit.snapvocab.quiz.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.ptit.snapvocab.quiz.domain.QuizQuestion;

@Repository
public interface QuizQuestionRepository extends JpaRepository<QuizQuestion, Long> {

	@Query("SELECT q.quiz.id FROM QuizQuestion q WHERE q.id = :id")
	Optional<Long> findQuizIdById(@Param("id") Long id);

	/** Tìm những từ trong danh sách đã được user trả lời đúng ở quiz khác hoàn thành trong khoảng [from, to). */
	@Query("SELECT DISTINCT q.topicItemId FROM QuizQuestion q WHERE q.quiz.user.id = :userId AND q.quiz.id <> :quizId "
			+ "AND q.quiz.status = vn.ptit.snapvocab.quiz.domain.enumeration.QuizStatus.COMPLETED "
			+ "AND q.quiz.completedAt >= :from AND q.quiz.completedAt < :to "
			+ "AND q.outcome = vn.ptit.snapvocab.quiz.domain.enumeration.QuizOutcome.CORRECT "
			+ "AND q.topicItemId IN :words")
	List<Long> findWordsCorrectInOtherQuizzes(@Param("userId") Long userId, @Param("quizId") Long quizId,
			@Param("words") Collection<Long> words, @Param("from") Instant from, @Param("to") Instant to);
}

