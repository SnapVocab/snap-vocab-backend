package vn.ptit.snapvocab.story.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.ptit.snapvocab.story.domain.dto.GenerateStoryRequest;
import vn.ptit.snapvocab.story.domain.dto.StoryDTO;
import vn.ptit.snapvocab.story.domain.dto.StoryListResponse;
import vn.ptit.snapvocab.story.domain.dto.StoryTopicSummaryDTO;
import vn.ptit.snapvocab.story.domain.dto.StoryTopicWordsResponse;
import vn.ptit.snapvocab.story.domain.dto.SubmitStoryClozeRequest;
import vn.ptit.snapvocab.story.domain.dto.SubmitStoryClozeResponse;
import vn.ptit.snapvocab.story.service.StoryService;
import vn.ptit.snapvocab.user.service.UserService;

@RestController
@RequestMapping("/api/stories")
@RequiredArgsConstructor
@Tag(name = "AI Context Stories")
public class StoryController {

	private final StoryService storyService;
	private final UserService userService;

	@GetMapping("/topics")
	@Operation(summary = "Danh sách topic hệ thống có thể dùng để tạo Truyện Chêm bằng AI")
	public ResponseEntity<List<StoryTopicSummaryDTO>> listTopics() {
		requireCurrentUserId();
		return ResponseEntity.ok(storyService.listSystemTopics());
	}

	@GetMapping("/topics/{topicId}/words")
	@Operation(summary = "Danh sách từ tiếng Anh trong một topic hệ thống")
	public ResponseEntity<StoryTopicWordsResponse> getTopicWords(@PathVariable Long topicId) {
		requireCurrentUserId();
		return ResponseEntity.ok(storyService.getSystemTopicWords(topicId));
	}

	/** Service chọn hoặc kiểm tra danh sách từ nguồn trước khi gửi yêu cầu tạo truyện. */
	@PostMapping("/generate")
	@Operation(summary = "Tạo Truyện Chêm tiếng Việt kết hợp tiếng Anh từ 3 đến 20 từ")
	public ResponseEntity<StoryDTO> generate(@Valid @RequestBody GenerateStoryRequest request) {
		Long userId = requireCurrentUserId();
		return ResponseEntity.status(HttpStatus.CREATED).body(storyService.generateStory(userId, request));
	}

	@GetMapping
	@Operation(summary = "Lịch sử truyện của người gọi và lượt tạo còn lại hôm nay")
	public ResponseEntity<StoryListResponse> list(
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size
	) {
		Long userId = requireCurrentUserId();
		return ResponseEntity.ok(storyService.listStories(userId, page, size));
	}

	@GetMapping("/{id}")
	@Operation(summary = "Đọc một truyện đã tạo")
	public ResponseEntity<StoryDTO> get(@PathVariable Long id) {
		Long userId = requireCurrentUserId();
		return ResponseEntity.ok(storyService.getStory(userId, id));
	}

	/** Gửi đáp án điền từ cho một truyện đã lưu. Service kiểm tra trước khi ghi kết quả và XP. */
	@PostMapping("/{id}/submit")
	@Operation(summary = "Nộp bài điền từ và nhận XP")
	public ResponseEntity<SubmitStoryClozeResponse> submit(
			@PathVariable Long id,
			@Valid @RequestBody SubmitStoryClozeRequest request
	) {
		Long userId = requireCurrentUserId();
		return ResponseEntity.ok(storyService.submitCloze(userId, id, request));
	}

	@DeleteMapping("/{id}")
	@Operation(summary = "Xóa một truyện khỏi lịch sử cá nhân")
	public ResponseEntity<Void> delete(@PathVariable Long id) {
		Long userId = requireCurrentUserId();
		storyService.deleteStory(userId, id);
		return ResponseEntity.noContent().build();
	}

	private Long requireCurrentUserId() {
		return userService.getCurrentUserId()
				.orElseThrow(() -> new IllegalStateException("Authenticated user not found"));
	}
}

