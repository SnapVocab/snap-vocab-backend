package vn.ptit.snapvocab.quiz.domain.dto;

import java.time.Instant;
import vn.ptit.snapvocab.quiz.domain.enumeration.QuizMode;

/** Phát đồng bộ trong transaction chốt quiz. Các xử lý sau dùng completedAt làm cùng một thời điểm. */
public record QuizCompletedEvent(Long quizId, Long userId, Long topicId, QuizMode mode, int totalUnits,
		int correctCount, Instant completedAt) {
}
