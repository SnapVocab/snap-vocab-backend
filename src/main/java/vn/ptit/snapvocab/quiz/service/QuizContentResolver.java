package vn.ptit.snapvocab.quiz.service;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;
import vn.ptit.snapvocab.vocab.domain.Template;
import vn.ptit.snapvocab.vocab.domain.TemplateField;
import vn.ptit.snapvocab.vocab.domain.Topic;
import vn.ptit.snapvocab.vocab.domain.dto.topic.TopicItemValueRow;
import vn.ptit.snapvocab.quiz.domain.enumeration.QuizErrorCode;
import vn.ptit.snapvocab.quiz.domain.enumeration.QuizMode;
import vn.ptit.snapvocab.vocab.domain.enumeration.SemanticRole;
import vn.ptit.snapvocab.vocab.repository.TemplateFieldRepository;
import vn.ptit.snapvocab.vocab.repository.TopicItemAttributeValueRepository;
import vn.ptit.snapvocab.quiz.exception.QuizException;

/** Đọc nội dung từ vựng theo vai trò của các thuộc tính trong template để chuyển cho bộ sinh câu hỏi. */
@Component
public class QuizContentResolver {

	static final Set<SemanticRole> SINGLETON_ROLES = EnumSet.of(SemanticRole.TARGET_WORD,
			SemanticRole.NATIVE_TRANSLATION, SemanticRole.DEFINITION);

	public record ItemContent(Long topicItemId, String targetWord, List<String> nativeTranslations,
			List<String> exampleSentences) {
		public ItemContent {
			Map<String, String> unique = new LinkedHashMap<>();
			for (String translation : nativeTranslations) {
				String key = QuizGenerator.normalize(translation);
				if (!key.isEmpty()) unique.putIfAbsent(key, translation.trim());
			}
			nativeTranslations = List.copyOf(unique.values());
		}
	}

	private final TemplateFieldRepository templateFieldRepository;
	private final TopicItemAttributeValueRepository valueRepository;

	public QuizContentResolver(TemplateFieldRepository templateFieldRepository,
			TopicItemAttributeValueRepository valueRepository) {
		this.templateFieldRepository = templateFieldRepository;
		this.valueRepository = valueRepository;
	}

	/** Xác định quiz cần đọc những loại nội dung nào từ template cho chế độ đã chọn. */
	public static Set<SemanticRole> requiredRoles(QuizMode mode) {
		return switch (mode) {
			// Câu nghe yêu cầu chọn cách viết, rồi mới hiện nghĩa để người học đối chiếu.
			case MCQ, MATCHING, LISTENING -> EnumSet.of(SemanticRole.TARGET_WORD, SemanticRole.NATIVE_TRANSLATION);
			case FILL_BLANK -> EnumSet.of(SemanticRole.TARGET_WORD, SemanticRole.EXAMPLE_SENTENCE);
		};
	}

	/**
	 * Dùng template đang hoạt động của topic được chọn để đọc nội dung của cả nhánh topic.
	 * Ví dụ với trắc nghiệm, thuộc tính 11 chứa từ cần học và thuộc tính 12 chứa nghĩa tiếng Việt.
	 * Hai dòng giá trị của cùng một mục từ được ghép thành một {@link ItemContent}.
	 */
	public List<ItemContent> resolve(Topic topic, QuizMode mode) {
		Template template = topic.getActiveTemplate();
		if (template == null) {
			throw new QuizException(QuizErrorCode.TOPIC_TEMPLATE_NOT_CONFIGURED,
					"Topic " + topic.getId() + " has no active template");
		}
		Map<Long, SemanticRole> roleByAttributeId = loadRolesByAttributeId(template, mode);
		List<Long> topicIds = new ArrayList<>();
		collectTopicIds(topic, topicIds);
		// Chỉ đọc những thuộc tính mà chế độ quiz cần. Mỗi dòng trả về mang ID mục từ và ID thuộc tính.
		List<TopicItemValueRow> rows = valueRepository.findItemValues(topicIds, roleByAttributeId.keySet());
		return groupItemContents(rows, roleByAttributeId);
	}

	/** Topic cha có thể chỉ chứa các topic con. Lấy từ ở cả nhánh để tạo quiz cho topic đã chọn. */
	private static void collectTopicIds(Topic topic, List<Long> ids) {
		ids.add(topic.getId());
		topic.getChildren().forEach(child -> collectTopicIds(child, ids));
	}

	/**
	 * Một thẻ dùng được cho trắc nghiệm hoặc ghép cặp khi template gắn đúng một trường TARGET_WORD và một trường NATIVE_TRANSLATION.
	 * Mỗi trường phải có đúng một giá trị có nội dung. Nhiệm vụ thêm từ cũng dùng quy tắc này.
	 */
	public Optional<ItemContent> resolveQuizReady(Topic topic, Long topicItemId) {
		Template template = topic.getActiveTemplate();
		if (template == null) {
			return Optional.empty();
		}
		Map<Long, SemanticRole> roleByAttributeId;
		try {
			roleByAttributeId = loadRolesByAttributeId(template, QuizMode.MCQ);
		} catch (QuizException unboundOrAmbiguous) {
			// Chỉ kiểm tra liên kết trường trực tiếp rồi báo lỗi. Giao dịch của bên gọi vẫn đang mở.
			return Optional.empty();
		}
		List<TopicItemValueRow> rows = valueRepository.findValuesOfItem(topicItemId, roleByAttributeId.keySet());
		return groupItemContents(rows, roleByAttributeId)
				.stream()
				.filter(c -> c.targetWord() != null && !c.nativeTranslations().isEmpty())
				.findFirst();
	}

	/** Đổi chiều map đã kiểm tra để tra vai trò từ ID thuộc tính có trên mỗi dòng dữ liệu. */
	private Map<Long, SemanticRole> loadRolesByAttributeId(Template template, QuizMode mode) {
		List<TemplateField> fields = templateFieldRepository.findByTemplateId(template.getId());
		Map<SemanticRole, Set<Long>> attributeIdsByRole = bindings(fields, requiredRoles(mode));
		if (mode == QuizMode.FILL_BLANK) {
			List<Long> translations = fields.stream()
					.filter(field -> field.getSemanticRole() == SemanticRole.NATIVE_TRANSLATION)
					.map(field -> field.getSchemaAttribute().getId()).distinct().toList();
			if (translations.size() == 1 && attributeIdsByRole.values().stream().noneMatch(ids -> ids.contains(translations.get(0)))) {
				attributeIdsByRole.put(SemanticRole.NATIVE_TRANSLATION, Set.of(translations.get(0)));
			}
		}

		// Ví dụ TARGET_WORD → [11] được đổi thành 11 → TARGET_WORD để đọc dòng có attributeId = 11.
		Map<Long, SemanticRole> roleByAttributeId = new HashMap<>();
		for (var binding : attributeIdsByRole.entrySet()) {
			for (Long attributeId : binding.getValue()) {
				roleByAttributeId.put(attributeId, binding.getKey());
			}
		}
		return roleByAttributeId;
	}

	/** Gom các dòng giá trị theo mục từ, rồi đặt từng giá trị vào đúng vai trò trong mục từ đó. */
	private static List<ItemContent> groupItemContents(List<TopicItemValueRow> rows,
			Map<Long, SemanticRole> roleByAttributeId) {
		Map<Long, Map<SemanticRole, Set<String>>> valuesByItem = new LinkedHashMap<>();
		for (TopicItemValueRow row : rows) {
			String value = row.value() == null ? "" : row.value().trim();
			if (value.isEmpty()) {
				continue;
			}
			SemanticRole role = roleByAttributeId.get(row.attributeId());
			Map<SemanticRole, Set<String>> valuesByRole = valuesByItem.computeIfAbsent(
					row.topicItemId(), itemId -> new EnumMap<>(SemanticRole.class));
			// Một mục từ có thể có nhiều câu ví dụ. Dùng tập hợp để bỏ giá trị trùng và giữ thứ tự đọc.
			valuesByRole.computeIfAbsent(role, key -> new LinkedHashSet<>()).add(value);
		}

		List<ItemContent> items = new ArrayList<>(valuesByItem.size());
		valuesByItem.forEach((itemId, values) -> items.add(new ItemContent(
				itemId,
				single(values.get(SemanticRole.TARGET_WORD)),
				List.copyOf(values.getOrDefault(SemanticRole.NATIVE_TRANSLATION, Set.of())),
				List.copyOf(values.getOrDefault(SemanticRole.EXAMPLE_SENTENCE, Set.of())))));
		return items;
	}

	/**
	 * Gom ID thuộc tính theo vai trò mà chế độ quiz yêu cầu, rồi kiểm tra cách gán vai trò trong template.
	 * Ví dụ TARGET_WORD phải có đúng một ID thuộc tính, còn EXAMPLE_SENTENCE có thể có nhiều ID.
	 * Trình sửa template dùng chung hàm này để báo lỗi cấu hình trước khi tạo quiz.
	 */
	public static Map<SemanticRole, Set<Long>> bindings(List<TemplateField> fields, Set<SemanticRole> requiredRoles) {
		Map<SemanticRole, Set<Long>> attributeIdsByRole = new EnumMap<>(SemanticRole.class);
		for (TemplateField field : fields) {
			SemanticRole role = field.getSemanticRole();
			if (role != null && requiredRoles.contains(role)) {
				Long attributeId = field.getSchemaAttribute().getId();
				attributeIdsByRole.computeIfAbsent(role, key -> new LinkedHashSet<>()).add(attributeId);
			}
		}

		// Duyệt các vai trò bắt buộc để phát hiện cả những vai trò template chưa gán thuộc tính nào.
		for (SemanticRole role : requiredRoles) {
			Set<Long> attributeIds = attributeIdsByRole.get(role);
			if (attributeIds == null || attributeIds.isEmpty()) {
				throw new QuizException(QuizErrorCode.SEMANTIC_ROLE_NOT_BOUND,
						"Active template binds no field to " + role, Map.of("semanticRole", role));
			}
			if (SINGLETON_ROLES.contains(role) && attributeIds.size() > 1) {
				throw new QuizException(QuizErrorCode.SEMANTIC_ROLE_AMBIGUOUS,
						"Active template binds " + role + " to " + attributeIds.size() + " attributes",
						Map.of("semanticRole", role));
			}
		}
		return attributeIdsByRole;
	}

	/** Chỉ lấy nội dung khi vai trò có đúng một giá trị phân biệt sau khi bỏ chuỗi rỗng và trùng. */
	private static String single(Set<String> values) {
		return values != null && values.size() == 1 ? values.iterator().next() : null;
	}
}

