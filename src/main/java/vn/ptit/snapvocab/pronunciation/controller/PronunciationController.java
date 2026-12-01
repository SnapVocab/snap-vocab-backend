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
	@Operation(summary = "List 7 pronunciation units and 36 IPA lessons with user progress")
	public ResponseEntity<CurriculumResponse> curriculum() {
		return ResponseEntity.ok(pronunciationService.getCurriculum(requireUserId()));
	}

	@GetMapping("/lessons/{lessonId}/sets")
	@Operation(summary = "List structured practice exercise sets with per-set progress for a pronunciation lesson")
	public ResponseEntity<LessonSetsResponse> lessonSets(@PathVariable Long lessonId) {
		return ResponseEntity.ok(pronunciationService.getLessonSets(requireUserId(), lessonId));
	}

	@GetMapping("/lessons/{lessonId}/items")
	@Operation(summary = "Get paginated practice items for a pronunciation lesson")
	public ResponseEntity<LessonItemsPageResponse> lessonItems(
			@PathVariable Long lessonId,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "10") int size) {
		return ResponseEntity.ok(pronunciationService.getLessonItems(requireUserId(), lessonId, page, size));
	}

	@GetMapping("/daily-focus")
	@Operation(summary = "Personalized 5 daily pronunciation words and weak IPA phonemes")
	public ResponseEntity<DailyFocusResponse> dailyFocus() {
		return ResponseEntity.ok(pronunciationService.getDailyFocus(requireUserId()));
	}

	@PostMapping(value = "/assess", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@Operation(summary = "Assess spoken audio against reference text using Azure Pronunciation Assessment")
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

