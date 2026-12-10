package vn.ptit.snapvocab.pronunciation.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import vn.ptit.snapvocab.pronunciation.domain.dto.PronunciationDtos.CurriculumResponse;
import vn.ptit.snapvocab.pronunciation.domain.dto.PronunciationDtos.DailyFocusResponse;
import vn.ptit.snapvocab.pronunciation.domain.dto.PronunciationDtos.LessonItemsPageResponse;
import vn.ptit.snapvocab.pronunciation.domain.dto.PronunciationDtos.LessonSetsResponse;
import vn.ptit.snapvocab.pronunciation.domain.dto.PronunciationDtos.PronunciationAssessResponse;
import vn.ptit.snapvocab.pronunciation.service.PronunciationService;
import vn.ptit.snapvocab.security.SecurityUtils;

@RestController
@RequestMapping("/api/pronunciation")
@RequiredArgsConstructor
@Tag(name = "Pronunciation")
public class PronunciationController {

	private final PronunciationService pronunciationService;

	@GetMapping("/curriculum")
	@Operation(summary = "Lộ trình gồm 7 nhóm và 36 bài phát âm IPA, kèm tiến độ cá nhân")
	public ResponseEntity<CurriculumResponse> curriculum() {
		return ResponseEntity.ok(pronunciationService.getCurriculum(requireUserId()));
	}

	@GetMapping("/lessons/{lessonId}/sets")
	@Operation(summary = "Danh sách nhóm bài tập của một bài phát âm, kèm tiến độ từng nhóm")
	public ResponseEntity<LessonSetsResponse> lessonSets(@PathVariable Long lessonId) {
		return ResponseEntity.ok(pronunciationService.getLessonSets(requireUserId(), lessonId));
	}

	@GetMapping("/lessons/{lessonId}/items")
	@Operation(summary = "Lấy các mục luyện phát âm của một bài học theo trang")
	public ResponseEntity<LessonItemsPageResponse> lessonItems(
			@PathVariable Long lessonId,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size) {
		return ResponseEntity.ok(pronunciationService.getLessonItems(requireUserId(), lessonId, page, size));
	}

	@GetMapping("/daily-focus")
	@Operation(summary = "Gợi ý 5 từ luyện hôm nay theo âm vị người học còn yếu")
	public ResponseEntity<DailyFocusResponse> dailyFocus() {
		return ResponseEntity.ok(pronunciationService.getDailyFocus(requireUserId()));
	}

	/** Nhận audio và văn bản mẫu từ multipart request rồi chuyển sang dịch vụ chấm âm. */
	@PostMapping(value = "/assess", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@Operation(summary = "Chấm bản ghi âm theo văn bản mẫu bằng Azure Speech")
	public ResponseEntity<PronunciationAssessResponse> assess(
			@RequestPart("audio") MultipartFile audio,
			@RequestParam("referenceText") String referenceText,
			@RequestParam(value = "wordId", required = false) Long wordId,
			@RequestParam(value = "lessonItemId", required = false) Long lessonItemId) {
		return ResponseEntity.ok(
				pronunciationService.assess(requireUserId(), audio, referenceText, wordId, lessonItemId));
	}

	private static Long requireUserId() {
		return SecurityUtils.getCurrentUserId()
				.orElseThrow(() -> new AccessDeniedException("Authentication required"));
	}
}

