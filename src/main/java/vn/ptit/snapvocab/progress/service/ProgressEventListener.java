package vn.ptit.snapvocab.progress.service;

import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import vn.ptit.snapvocab.progress.domain.enumeration.LearningEventType;
import vn.ptit.snapvocab.quiz.domain.dto.QuizCompletedEvent;
import vn.ptit.snapvocab.study.domain.dto.SrsReviewCompletedEvent;

/** Chạy đồng bộ trong transaction phát sự kiện để ghi tiến độ cùng lúc với hành động học. */
@Component
@RequiredArgsConstructor
public class ProgressEventListener {

	private final ProgressService progressService;

	@EventListener
	public void onQuizCompleted(QuizCompletedEvent event) {
		progressService.record(event.userId(), LearningEventType.QUIZ_COMPLETED,
				"QUIZ_COMPLETED:" + event.quizId(),
				Map.of("quizId", event.quizId(), "topicId", event.topicId(), "mode", event.mode().name(),
						"totalUnits", event.totalUnits(), "correctCount", event.correctCount()),
				event.completedAt());
	}

	@EventListener
	public void onSrsReviewCompleted(SrsReviewCompletedEvent event) {
		Map<String, Object> metadata = new LinkedHashMap<>(Map.of("collectionId", event.collectionId(),
				"topicItemId", event.topicItemId(), "reviewNumber", event.reviewNumber(), "rating", event.rating().name()));
		// Để trống khi thiếu dữ liệu, ví dụ lượt ôn đầu hoặc sự kiện từ phiên bản chưa ghi trường này.
		if (event.stateBefore() != null) {
			metadata.put("stateBefore", event.stateBefore());
		}
		if (event.daysSinceLastReview() != null) {
			metadata.put("daysSinceLastReview", event.daysSinceLastReview());
		}
		if (event.retrievability() != null) {
			metadata.put("retrievability", event.retrievability());
		}
		progressService.record(event.userId(), LearningEventType.SRS_REVIEW_COMPLETED, event.sourceKey(), metadata,
				event.reviewedAt());
	}
}
