package vn.ptit.snapvocab.share.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.ptit.snapvocab.security.SecurityUtils;
import vn.ptit.snapvocab.share.dto.ShareImportRequest;
import vn.ptit.snapvocab.share.dto.ShareImportResultDTO;
import vn.ptit.snapvocab.share.dto.SharePreviewDTO;
import vn.ptit.snapvocab.share.dto.ShareSettingsRequest;
import vn.ptit.snapvocab.share.dto.ShareStatusDTO;
import vn.ptit.snapvocab.share.service.CollectionShareService;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Tag(name = "Collection sharing")
public class CollectionShareController {

	private final CollectionShareService shareService;

	@GetMapping("/collections/{collectionId:[0-9]+}/share")
	@Operation(summary = "Sharing state of one of the learner's collections (code shown as SV-XXXX-XXXX)")
	public ResponseEntity<ShareStatusDTO> status(@PathVariable Long collectionId) {
		return ResponseEntity.ok(shareService.status(currentUserId(), collectionId));
	}

	@PostMapping("/collections/{collectionId:[0-9]+}/share")
	@Operation(summary = "Turn sharing on (a new code when it was off); already on keeps the code")
	public ResponseEntity<ShareStatusDTO> enable(@PathVariable Long collectionId,
			@RequestBody(required = false) ShareSettingsRequest request) {
		return ResponseEntity.ok(shareService.enable(currentUserId(), collectionId,
				request == null ? null : request.includeImages()));
	}

	@PatchMapping("/collections/{collectionId:[0-9]+}/share")
	@Operation(summary = "Change whether imports of the current code take card images")
	public ResponseEntity<ShareStatusDTO> update(@PathVariable Long collectionId,
			@RequestBody ShareSettingsRequest request) {
		return ResponseEntity.ok(shareService.update(currentUserId(), collectionId, request.includeImages()));
	}

	@DeleteMapping("/collections/{collectionId:[0-9]+}/share")
	@Operation(summary = "Turn sharing off; copies already made stay with their learners")
	public ResponseEntity<Void> disable(@PathVariable Long collectionId) {
		shareService.disable(currentUserId(), collectionId);
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/shares/preview")
	@Operation(summary = "What a code shares; `code` may be the whole pasted share message")
	public ResponseEntity<SharePreviewDTO> preview(@RequestParam String code) {
		return ResponseEntity.ok(shareService.preview(currentUserId(), code));
	}

	@PostMapping("/shares/import")
	@Operation(summary = "Copy the shared collection into the learner's library")
	public ResponseEntity<ShareImportResultDTO> importShare(@RequestBody ShareImportRequest request) {
		return ResponseEntity.ok(shareService.importShare(currentUserId(), request.code()));
	}

	private static Long currentUserId() {
		return SecurityUtils.getCurrentUserId().orElseThrow(() -> new AccessDeniedException("Authentication required"));
	}
}
