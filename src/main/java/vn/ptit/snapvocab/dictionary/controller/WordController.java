package vn.ptit.snapvocab.dictionary.controller;

import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.ptit.snapvocab.common.dto.PaginationObject;
import vn.ptit.snapvocab.dictionary.domain.dto.BatchLookupRequest;
import vn.ptit.snapvocab.dictionary.domain.dto.LookupResultDTO;
import vn.ptit.snapvocab.dictionary.domain.dto.MyWordDTO;
import vn.ptit.snapvocab.dictionary.domain.dto.WordSuggestDTO;
import vn.ptit.snapvocab.dictionary.service.WordService;

/** Điểm vào tra từ điển, gợi ý từ và quản lý danh sách từ cá nhân. */
@RestController
@RequestMapping("/api/words")
@RequiredArgsConstructor
public class WordController {

	private final WordService wordService;

	/** Lấy danh sách từ đã lưu của user hiện tại theo trang. */
	@GetMapping("/my")
	public ResponseEntity<PaginationObject<List<MyWordDTO>>> getMyWords(Pageable pageable) {
		return ResponseEntity.ok(wordService.getMyWords(pageable));
	}

	/** Gắn mục từ vào danh sách cá nhân của user hiện tại. */
	@PutMapping("/my/{wordId}")
	public ResponseEntity<Void> addMyWord(@PathVariable Long wordId) {
		wordService.addMyWord(wordId);
		return ResponseEntity.noContent().build();
	}

	/** Bỏ mục từ khỏi danh sách đã lưu của user hiện tại. */
	@DeleteMapping("/my/{wordId}")
	public ResponseEntity<Void> removeMyWord(@PathVariable Long wordId) {
		wordService.removeMyWord(wordId);
		return ResponseEntity.noContent().build();
	}

	/** Tra một mục từ tiếng Anh theo chuỗi q. */
	@GetMapping("/lookup")
	public ResponseEntity<LookupResultDTO> getWord(@RequestParam(required = true) String q) {
		LookupResultDTO result = wordService.getWordByEnglish(q);
		return ResponseEntity.ok(result);
	}

	/** Tra theo lô các từ client gửi. */
	@PostMapping("/lookup")
	public ResponseEntity<List<LookupResultDTO>> getWords(
			@RequestBody @Valid BatchLookupRequest batchLookupRequest) {
		List<LookupResultDTO> results = wordService.getWordsByEnglish(batchLookupRequest);
		return ResponseEntity.ok(results);
	}

	/** Gợi ý mục từ theo tiền tố để app dùng khi người học gõ. */
	@GetMapping("/suggest")
	public ResponseEntity<PaginationObject<List<WordSuggestDTO>>> getSuggestions(
			@RequestParam(required = true) String q, Pageable pageable) {
		return ResponseEntity.ok(wordService.getSuggestions(q, pageable));
	}

	/** Đọc mục từ trực tiếp theo ID, ví dụ khi app mở một từ đã lưu. */
	@GetMapping("/{id}")
	public ResponseEntity<LookupResultDTO> getWordById(@PathVariable(required = true) Long id) {
		return ResponseEntity.ok(wordService.getWordById(id));
	}
}

