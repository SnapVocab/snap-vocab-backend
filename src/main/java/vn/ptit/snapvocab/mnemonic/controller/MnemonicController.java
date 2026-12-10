package vn.ptit.snapvocab.mnemonic.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.ptit.snapvocab.mnemonic.dto.LeechListDTO;
import vn.ptit.snapvocab.mnemonic.dto.MnemonicResultDTO;
import vn.ptit.snapvocab.mnemonic.service.MnemonicService;
import vn.ptit.snapvocab.security.SecurityUtils;

@RestController
@RequestMapping("/api/study")
@RequiredArgsConstructor
@Tag(name = "Study mnemonics")
public class MnemonicController {

	private final MnemonicService mnemonicService;

	/** Service đọc số lần quên trước khi giữ lượt tạo. Nếu có mẹo cũ, lượt tạo lại có thể thay nội dung cho thẻ đó. */
	@PostMapping("/items/{topicItemId}/mnemonic")
	@Operation(summary = "Tạo hoặc tạo lại mẹo nhớ AI cho từ đã bị quên ít nhất hai lần")
	public ResponseEntity<MnemonicResultDTO> generate(@PathVariable Long topicItemId) {
		return ResponseEntity.ok(mnemonicService.generate(currentUserId(), topicItemId));
	}

	@DeleteMapping("/items/{topicItemId}/mnemonic")
	@Operation(summary = "Xóa mẹo nhớ cá nhân của một từ")
	public ResponseEntity<Void> delete(@PathVariable Long topicItemId) {
		mnemonicService.delete(currentUserId(), topicItemId);
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/leeches")
	@Operation(summary = "Danh sách từ hay quên, mẹo nhớ đã có và lượt tạo AI còn lại hôm nay")
	public ResponseEntity<LeechListDTO> leeches(@RequestParam(defaultValue = "20") int limit) {
		return ResponseEntity.ok(mnemonicService.leeches(currentUserId(), limit));
	}

	private static Long currentUserId() {
		return SecurityUtils.getCurrentUserId().orElseThrow(() -> new AccessDeniedException("Authentication required"));
	}
}
