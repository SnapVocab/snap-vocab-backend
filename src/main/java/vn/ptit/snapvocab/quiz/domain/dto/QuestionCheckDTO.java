package vn.ptit.snapvocab.quiz.domain.dto;

import vn.ptit.snapvocab.quiz.domain.enumeration.QuizOutcome;

/** meaning chỉ có ở chế độ nghe và được trả sau khi user chọn đáp án. */
public record QuestionCheckDTO(Long questionId, QuizOutcome outcome, boolean correct, String correctAnswer,
		String correctOptionKey, String meaning) {
}
