package vn.ptit.snapvocab.quiz.domain.dto;

import java.time.Instant;
import java.util.List;
import vn.ptit.snapvocab.quiz.domain.enumeration.QuizDirection;
import vn.ptit.snapvocab.quiz.domain.enumeration.QuizMode;
import vn.ptit.snapvocab.quiz.domain.enumeration.QuizOutcome;
import vn.ptit.snapvocab.quiz.domain.enumeration.QuizStatus;

public record QuizResultDTO(
		Long quizId,
		QuizStatus status,
		QuizMode mode,
		QuizDirection direction,
		Long topicId,
		String topicName,
		Summary summary,
		Instant completedAt,
		Instant cancelledAt,
		Long durationSeconds,
		Xp xp,
		List<Item> items) {

	/** XP thực tế đã ghi cho quiz. Trả null trước khi hoàn thành có câu đúng. bonus dương khi đã áp dụng booster. */
	public record Xp(int baseAmount, int bonusAmount, int amount) {
	}

	public record Summary(int totalUnits, int correctCount, int incorrectCount, double accuracy) {
	}

	public record Item(Long questionId, int position, Integer roundNo, String prompt, String learnerAnswer,
			String correctAnswer, QuizOutcome outcome, boolean resolved, int attemptCount, String meaning) {
	}
}

