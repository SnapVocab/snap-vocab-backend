package vn.ptit.snapvocab.vocab.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.ptit.snapvocab.audit.domain.dto.AuditReasonRequest;
import vn.ptit.snapvocab.vocab.domain.dto.topic.HiddenTopicDTO;
import vn.ptit.snapvocab.vocab.domain.dto.topic.TopicDTO;
import vn.ptit.snapvocab.vocab.domain.dto.topic.UpdateTopicDTO;
import vn.ptit.snapvocab.vocab.service.TopicService;

/**
 * API admin sửa, ẩn, khôi phục và xóa topic hệ thống. Việc tạo topic, sửa thẻ và chọn mẫu dùng API topic và collection chung.
 */
@RestController
@RequestMapping("/api/admin/topics")
@RequiredArgsConstructor
@Tag(name = "Admin Topics")
public class AdminTopicController {

	private final TopicService topicService;

	@PutMapping("/{id}")
	@Operation(summary = "Sửa tên hoặc mô tả của topic hệ thống và ghi audit")
	public ResponseEntity<TopicDTO> update(@PathVariable Long id, @Valid @RequestBody UpdateTopicDTO body) {
		return ResponseEntity.ok(topicService.updateSystemTopic(id, body));
	}

	@GetMapping("/hidden")
	@Operation(summary = "Danh sách topic đã ẩn trong một bộ từ hệ thống, mới nhất trước, kèm số người đã học")
	public ResponseEntity<List<HiddenTopicDTO>> hidden(@RequestParam Long collectionId) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(topicService.hiddenSystemTopics(collectionId));
	}

	/** Ẩn cả nhánh với một mốc thời gian để biết topic con nào cần khôi phục cùng cha. */
	@PostMapping("/{id}/hide")
	@Operation(summary = "Ẩn topic và các topic con, giữ lịch ôn hiện tại. Cần lý do")
	public ResponseEntity<HiddenTopicDTO> hide(@PathVariable Long id, @RequestBody(required = false) AuditReasonRequest body) {
		return ResponseEntity.ok(topicService.hideSystemTopic(id, body == null ? null : body.reason()));
	}

	@PostMapping("/{id}/restore")
	@Operation(summary = "Khôi phục topic và các topic con bị ẩn cùng lúc")
	public ResponseEntity<TopicDTO> restore(@PathVariable Long id, @RequestBody(required = false) AuditReasonRequest body) {
		return ResponseEntity.ok(topicService.restoreSystemTopic(id, body == null ? null : body.reason()));
	}

	/** Service khóa và kiểm tra lịch sử học trước khi xóa. Topic đã có dữ liệu học phải được bảo vệ. */
	@DeleteMapping("/{id}")
	@Operation(summary = "Xóa hẳn topic hệ thống chưa ai học và không có topic con. Lý do dài từ 10 đến 500 ký tự")
	public ResponseEntity<Void> delete(@PathVariable Long id, @RequestBody(required = false) AuditReasonRequest body) {
		topicService.deleteSystemTopic(id, body == null ? null : body.reason());
		return ResponseEntity.noContent().build();
	}
}
