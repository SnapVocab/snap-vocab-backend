package vn.ptit.snapvocab.study.controller;

import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;
import vn.ptit.snapvocab.study.service.CollectionStudyPlanner;
import vn.ptit.snapvocab.study.domain.dto.StudyCountsDTO;
import vn.ptit.snapvocab.vocab.domain.enumeration.CollectionType;
import vn.ptit.snapvocab.security.SecurityUtils;
import vn.ptit.snapvocab.study.domain.dto.ReviewResultDTO;
import vn.ptit.snapvocab.study.domain.dto.LibraryStudySettingsDTO;
import vn.ptit.snapvocab.study.domain.dto.StudyCollectionDTO;
import vn.ptit.snapvocab.study.domain.dto.StudyQueueDTO;
import vn.ptit.snapvocab.study.domain.dto.StudyTodayDTO;
import vn.ptit.snapvocab.study.domain.dto.SubmitRatingRequest;
import vn.ptit.snapvocab.study.service.StudyService;

/** Các API của tab Học, gồm tổng quan hôm nay, phiên học qua nhiều bộ từ và thư viện. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/study")
public class TodayStudyController {
	private final StudyService studyService;
    private final CollectionStudyPlanner planner;

    /** Trả số thẻ ôn và thẻ mới cho màn hình Học. */
    @GetMapping("/counts")
    public ResponseEntity<List<StudyCountsDTO>> counts(@RequestParam(required = false) CollectionType type) {
        return ResponseEntity.ok(planner.allCounts(currentUserId(), type));
    }

	/** Lấy hạn mức học mỗi ngày của mọi bộ từ trong thư viện. */
	@GetMapping("/settings")
	public ResponseEntity<List<LibraryStudySettingsDTO>> getLibrarySettings() {
		return ResponseEntity.ok(studyService.getLibrarySettings(currentUserId()));
	}

	/** Lấy hạn mức, số đã học và số thẻ phiên kế tiếp theo trạng thái hiện tại của thư viện. */
	@GetMapping("/today")
	public ResponseEntity<StudyTodayDTO> getToday() {
		return ResponseEntity.ok(studyService.getToday(currentUserId()));
	}

	/** Lấy phiên học hôm nay, có thể ghép thẻ từ nhiều bộ từ. */
	@GetMapping("/queue")
	public ResponseEntity<StudyQueueDTO> getQueue() {
		return ResponseEntity.ok(studyService.getTodayQueue(currentUserId()));
	}

	/** Liệt kê các bộ từ trong thư viện học của người đang gọi. */
	@GetMapping("/collections")
	public ResponseEntity<List<StudyCollectionDTO>> getLibrary() {
		return ResponseEntity.ok(studyService.getLibrary(currentUserId()));
	}

	/** Chấm một thẻ từ phiên học chung. Service tìm bộ từ nguồn của thẻ để áp đúng hạn mức. */
	@PostMapping("/items/{topicItemId}/reviews")
	public ResponseEntity<ReviewResultDTO> submitRating(@PathVariable Long topicItemId,
			@Valid @RequestBody SubmitRatingRequest request,
			@RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
		return ResponseEntity.ok(studyService.submitTodayRating(currentUserId(), topicItemId, request.rating(),
				idempotencyKey));
	}

	private Long currentUserId() {
		return SecurityUtils.getCurrentUserId()
				.orElseThrow(() -> new AccessDeniedException("Authentication required"));
	}
}
