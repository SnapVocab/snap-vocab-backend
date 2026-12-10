package vn.ptit.snapvocab.vocab.controller;

import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.ptit.snapvocab.common.dto.CursorPaginationResponse;
import vn.ptit.snapvocab.common.dto.PaginationObject;
import vn.ptit.snapvocab.vocab.domain.dto.topic.CreateTopicItemDTO;
import vn.ptit.snapvocab.user.service.UserService;
import vn.ptit.snapvocab.vocab.domain.dto.topic.CreateTopicSchemaDTO;
import vn.ptit.snapvocab.vocab.domain.dto.topic.DefaultTopicDTO;
import vn.ptit.snapvocab.vocab.domain.dto.topic.TopicDTO;
import vn.ptit.snapvocab.vocab.domain.dto.topic.TopicItemData;
import vn.ptit.snapvocab.vocab.domain.dto.topic.TopicSchemaDTO;
import vn.ptit.snapvocab.vocab.service.DefaultTopicService;
import vn.ptit.snapvocab.vocab.service.TopicService;

/** Điểm vào để đọc và sửa thẻ, schema và template của topic. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/topics")
@Slf4j
public class TopicController {

	private final TopicService topicService;
	private final DefaultTopicService defaultTopicService;
	private final UserService userService;

	/**
	 * Lấy topic mặc định cho người học. Dùng POST vì lần đầu có thể tạo bản ghi, lần sau trả chủ đề hiện có.
	 */
	@PostMapping("/default")
	public ResponseEntity<DefaultTopicDTO> getOrCreateDefaultTopic() {
		Long userId = userService.getCurrentUserId()
				.orElseThrow(() -> new AccessDeniedException("Authentication required"));
		log.info("[POST: /default] Resolving default topic for userId: {}", userId);
		return ResponseEntity.ok(defaultTopicService.getOrCreate(userId));
	}

	/** Lấy một trang thẻ sau khi xác minh topic còn hiển thị với người đang gọi. */
	@GetMapping("/{topicId}")
	public ResponseEntity<PaginationObject<List<TopicItemData>>> getTopicItems(
			@PathVariable Long topicId, Pageable pageable) {
		log.info("[GET: /{}/items] Fetching topic items for topicId: {}", topicId, topicId);
		topicService.ensureVisible(topicId); // Kiểm tra trước cache để topic đã ẩn không còn được trả qua dữ liệu trang cũ.
		return ResponseEntity.ok(topicService.getTopicItems(topicId, pageable));
	}

	/** Cho app biết từ đã có sẵn trong topic ngay lúc chọn, trước khi điền thẻ. */
	@GetMapping("/{topicId}/items/contains")
	public ResponseEntity<WordInTopicDTO> containsWord(@PathVariable Long topicId, @RequestParam String word) {
		return ResponseEntity.ok(new WordInTopicDTO(topicService.containsWord(topicId, word)));
	}

	public record WordInTopicDTO(boolean exists) {
	}

	/** Đọc thẻ theo cặp topicId và itemId để giữ phạm vi đúng topic. */
	@GetMapping("/{topicId}/items/{itemId}")
	public ResponseEntity<TopicItemData> getTopicItem(
			@PathVariable Long topicId, @PathVariable Long itemId) {
		log.info("[GET: /{}/items/{}] Fetching topic item", topicId, itemId);
		topicService.ensureVisible(topicId); // Kiểm tra trạng thái hiển thị trước khi trả dữ liệu cache.
		return ResponseEntity.ok(topicService.getTopicItem(topicId, itemId));
	}

	/** Lấy các nhóm và trường để app biết cách nhập và hiển thị dữ liệu thẻ. */
	@GetMapping("/{topicId}/schema")
	public ResponseEntity<TopicSchemaDTO> getTopicSchema(@PathVariable Long topicId) {
		log.info("[GET: /{}/schema] Fetching topic schema for topicId: {}", topicId, topicId);
		// Vẫn trả schema của topic đã ẩn để app vẽ các thẻ còn trong lịch ôn. Chỉ trả cấu hình, không trả danh sách từ.
		return ResponseEntity.ok(topicService.getTopicSchema(topicId));
	}

	/** Tạo cấu trúc thẻ mới và gắn với topic hiện tại. */
	@PostMapping("/{topicId}/schema")
	public ResponseEntity<TopicSchemaDTO> createTopicSchema(
			@PathVariable Long topicId,
			@Valid @RequestBody CreateTopicSchemaDTO createTopicSchemaDTO
	) {
		log.info("[POST: /{}/schema] Creating topic schema for topicId: {}", topicId, topicId);
		return ResponseEntity.ok(topicService.createTopicSchema(topicId, createTopicSchemaDTO));
	}

	/** Chọn một schema đã có cho topic. Service kiểm tra trước khi thay cấu trúc. */
	@PutMapping("/{topicId}/schema/{schemaId}")
	public ResponseEntity<TopicSchemaDTO> assignSchemaToTopic(
			@PathVariable Long topicId,
			@PathVariable Long schemaId
	) {
		log.info("[PUT: /{}/schema/{}}] Assigning schema to topic for topicId: {}, schemaId: {}",
				topicId, schemaId, topicId, schemaId);
		return ResponseEntity.ok(topicService.assignSchemaToTopic(topicId, schemaId));
	}

	/** Tách cấu trúc dùng chung thành bản sao cần thiết để người học tùy biến riêng cho topic. */
	@PostMapping("/{topicId}/schema/fork")
	public ResponseEntity<TopicSchemaDTO> forkTopicSchema(@PathVariable Long topicId) {
		log.info("[POST: /{}/schema/fork] Forking topic schema for topicId: {}", topicId, topicId);
		return ResponseEntity.ok(topicService.forkTopicSchema(topicId));
	}

	/** Đổi mẫu hiển thị đang dùng của topic, với mẫu thuộc cùng schema. */
	@PutMapping("/{topicId}/active-template/{templateId}")
	public ResponseEntity<TopicDTO> setActiveTemplate(
			@PathVariable Long topicId,
			@PathVariable Long templateId
	) {
		log.info(
				"[PUT: /{}/active-template/{}}] Setting active template for topicId: {}, templateId: {}",
				topicId, templateId, topicId, templateId);
		return ResponseEntity.ok(topicService.setActiveTemplate(topicId, templateId));
	}

	/** Tạo thẻ mới. Có thể gửi ID lượt scan để ghi nguồn của từ đã lưu. */
	@PostMapping("/{topicId}/items")
	public ResponseEntity<TopicItemData> addTopicItem(
			@PathVariable Long topicId,
			@Valid @RequestBody CreateTopicItemDTO createTopicItemDTO,
			@RequestParam(required = false) String scanRequestId
	) {
		log.info("[POST: /{}/items] Adding topic item with topicId: {}, createTopicItemDTO: {}",
				topicId, topicId, createTopicItemDTO);
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(topicService.addTopicItem(topicId, createTopicItemDTO, scanRequestId));
	}

	/** Sửa dữ liệu của thẻ theo schema trong topic hiện tại. */
	@PutMapping("/{topicId}/items/{itemId}")
	public ResponseEntity<TopicItemData> updateTopicItem(
			@PathVariable Long topicId,
			@PathVariable Long itemId,
			@Valid @RequestBody CreateTopicItemDTO updateTopicItemDTO
	) {
		log.info("[PUT: /{}/items/{}] Updating topic item", topicId, itemId);
		return ResponseEntity.ok(topicService.updateTopicItem(topicId, itemId, updateTopicItemDTO));
	}

	/** Gỡ thẻ khi qua kiểm tra quyền và ràng buộc lịch sử học. */
	@DeleteMapping("/{topicId}/items/{itemId}")
	public ResponseEntity<Void> deleteTopicItem(
			@PathVariable Long topicId, @PathVariable Long itemId) {
		log.info("[DELETE: /{}/items/{}] Deleting topic item", topicId, itemId);
		topicService.deleteTopicItem(topicId, itemId);
		return ResponseEntity.noContent().build();
	}

	/** Lấy lô thẻ kế tiếp theo cursor sau khi kiểm tra topic còn được hiển thị. */
	@GetMapping("/{topicId}/cursor")
	public ResponseEntity<CursorPaginationResponse<List<TopicItemData>>> getTopicItemsByCursor(
			@PathVariable Long topicId, @RequestParam(required = false) Long cursor,
			@RequestParam(defaultValue = "20") Long limit) {
		log.info(
				"[GET: /{}/cursor] Fetching topic items by cursor for topicId: {}, cursor: {}, limit: {}",
				topicId, topicId, cursor, limit);
		topicService.ensureVisible(topicId); // Kiểm tra trạng thái hiển thị trước khi dùng trang lưu trong cache.
		return ResponseEntity.ok(topicService.getTopicItemsByCursor(topicId, cursor, limit));
	}
}
