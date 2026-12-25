package vn.ptit.snapvocab.vocab.config;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.ptit.snapvocab.vocab.domain.Schema;
import vn.ptit.snapvocab.vocab.domain.SchemaAttribute;
import vn.ptit.snapvocab.vocab.domain.SchemaAttributeGroup;
import vn.ptit.snapvocab.vocab.domain.Template;
import vn.ptit.snapvocab.vocab.domain.TemplateElement;
import vn.ptit.snapvocab.vocab.domain.TemplateField;
import vn.ptit.snapvocab.vocab.domain.enumeration.CardSide;
import vn.ptit.snapvocab.vocab.domain.enumeration.DataType;
import vn.ptit.snapvocab.vocab.domain.enumeration.SemanticRole;
import vn.ptit.snapvocab.vocab.domain.enumeration.TemplateElementType;
import vn.ptit.snapvocab.vocab.repository.SchemaAttributeGroupRepository;
import vn.ptit.snapvocab.vocab.repository.SchemaRepository;
import vn.ptit.snapvocab.vocab.repository.TemplateRepository;

/**
 * Chạy lúc backend khởi động để bổ sung semanticRole còn thiếu trên template DEFAULT_ENGLISH cũ.
 * Có thể chạy lại vì mỗi role đã gắn đúng attribute sẽ được bỏ qua. Seed hiện tại đã gắn sẵn các role này:
 * <ul>
 * <li>{@code examples.native_translation} (legacy translations.translation or main.translation) → {@code NATIVE_TRANSLATION}</li>
 * <li>{@code examples.content} → {@code EXAMPLE_SENTENCE}</li>
 * <li>Gắn {@code PHONETIC} trực tiếp lên field {@code main.phonetic} đang hiển thị.</li>
 * </ul>
 * Hai role dịch nghĩa và câu ví dụ được thêm dưới dạng field ẩn khi còn thiếu. Migration tìm attribute theo tên
 * nhóm và trường. Khi chạy Quiz, Resolver đọc {@code TemplateField.semanticRole} để lấy dữ liệu.
 *
 * <p>Schema cá nhân phải khớp cấu trúc DEFAULT_ENGLISH. Chế độ {@code REPORT} mặc định chỉ ghi những
 * binding dự kiến. {@code snapvocab.semantic-binding.fork-mode=APPLY} mới ghi các thay đổi này vào DB.
 */
@Component
@Slf4j
public class SemanticBindingMigration {

	static final String DEFAULT_SCHEMA_CODE = "DEFAULT_ENGLISH";
	static final Set<String> SYSTEM_TEMPLATE_CODES = Set.of("STANDARD", "LISTENING", "REVERSE");

	record Binding(String groupName, String attributeName, SemanticRole role) {
	}

	static final List<Binding> BINDINGS = List.of(
			new Binding("main", "translation", SemanticRole.NATIVE_TRANSLATION),
			new Binding("examples", "content", SemanticRole.EXAMPLE_SENTENCE));

	public enum ForkMode {
		REPORT, APPLY
	}

	/** Một dòng báo cáo cho mỗi schema đã kiểm tra. */
	public record Entry(Long schemaId, boolean defaultSchema, boolean eligible, String reason,
			int bindingsAdded, int bindingsPlanned) {
	}

	private final SchemaRepository schemaRepository;
	private final SchemaAttributeGroupRepository groupRepository;
	private final TemplateRepository templateRepository;
	private final ForkMode forkMode;

	public SemanticBindingMigration(SchemaRepository schemaRepository,
			SchemaAttributeGroupRepository groupRepository,
			TemplateRepository templateRepository,
			@Value("${snapvocab.semantic-binding.fork-mode:REPORT}") ForkMode forkMode) {
		this.schemaRepository = schemaRepository;
		this.groupRepository = groupRepository;
		this.templateRepository = templateRepository;
		this.forkMode = forkMode;
	}

	@Transactional
	public List<Entry> migrate() {
		return migrate(forkMode);
	}

	@Transactional
	public List<Entry> migrate(ForkMode mode) {
		List<Entry> report = new ArrayList<>();
		Optional<Schema> defaultSchema = schemaRepository.findByCode(DEFAULT_SCHEMA_CODE);
		if (defaultSchema.isEmpty()) {
			log.warn("Semantic binding migration skipped: schema {} not found", DEFAULT_SCHEMA_CODE);
			return report;
		}

		Schema def = defaultSchema.get();
		List<SchemaAttributeGroup> defGroups = groupRepository.findBySchemaIdWithAttributes(def.getId());
		report.add(migrateSchema(def, defGroups, true, true));

		for (Schema schema : schemaRepository.findByIsSystemFalse()) {
			if (schema.getCode() != null) {
				continue;
			}
			List<SchemaAttributeGroup> groups = groupRepository.findBySchemaIdWithAttributes(schema.getId());
			List<Template> templates = templateRepository.findBySchemaId(schema.getId());
			String mismatch = structuralMismatch(defGroups, groups, templates);
			if (mismatch != null) {
				report.add(new Entry(schema.getId(), false, false, mismatch, 0, 0));
				continue;
			}
			report.add(migrateSchema(schema, groups, false, mode == ForkMode.APPLY));
		}

		for (Entry e : report) {
			log.info("Semantic binding migration [{}] schema={} default={} eligible={} added={} planned={} {}",
					mode, e.schemaId(), e.defaultSchema(), e.eligible(), e.bindingsAdded(),
					e.bindingsPlanned(), e.reason() == null ? "" : "reason=" + e.reason());
		}
		return report;
	}

	private Entry migrateSchema(Schema schema, List<SchemaAttributeGroup> groups, boolean isDefault,
			boolean apply) {
		Map<Binding, SchemaAttribute> targets = new LinkedHashMap<>();
		for (Binding b : BINDINGS) {
			SchemaAttribute attr = b.role() == SemanticRole.NATIVE_TRANSLATION
					? uniqueAttribute(groups, "examples", "native_translation") : null;
			if (attr == null && b.role() == SemanticRole.NATIVE_TRANSLATION) {
				attr = uniqueAttribute(groups, "translations", b.attributeName());
			}
			if (attr == null) attr = uniqueAttribute(groups, b.groupName(), b.attributeName());
			if (attr == null) {
				return new Entry(schema.getId(), isDefault, false,
						"attribute " + b.groupName() + "." + b.attributeName() + " missing or ambiguous", 0, 0);
			}
			targets.put(b, attr);
		}

		int planned = 0;
		int added = 0;
		List<String> conflicts = new ArrayList<>();
		for (Template template : templateRepository.findBySchemaId(schema.getId())) {
			if (!SYSTEM_TEMPLATE_CODES.contains(template.getCode())) {
				continue;
			}
			// Gắn role phiên âm lên field đã có để client đọc được mà bố cục giữ nguyên.
			SchemaAttribute phonetic = uniqueAttribute(groups, "main", "phonetic");
			boolean hasPhoneticRole = template.getElements().stream()
					.map(TemplateElement::getField).filter(Objects::nonNull)
					.anyMatch(f -> f.getSemanticRole() == SemanticRole.PHONETIC);
			if (phonetic != null && !hasPhoneticRole) {
				List<TemplateField> phoneticFields = template.getElements().stream()
						.map(TemplateElement::getField).filter(Objects::nonNull)
						.filter(f -> !f.isHidden() && f.getSemanticRole() == null
								&& Objects.equals(f.getSchemaAttribute().getId(), phonetic.getId()))
						.toList();
				if (!phoneticFields.isEmpty()) {
					planned++;
					if (apply) {
						phoneticFields.forEach(f -> f.setSemanticRole(SemanticRole.PHONETIC));
						added++;
					}
				}
			}
			for (Map.Entry<Binding, SchemaAttribute> t : targets.entrySet()) {
				SemanticRole role = t.getKey().role();
				SchemaAttribute attr = t.getValue();
				List<TemplateField> sameRole = template.getElements().stream()
						.map(TemplateElement::getField)
						.filter(Objects::nonNull)
						.filter(f -> f.getSemanticRole() == role)
						.toList();
				if (sameRole.stream().anyMatch(f -> Objects.equals(f.getSchemaAttribute().getId(), attr.getId()))) {
					continue; // Binding đã có cho đúng attribute nên bỏ qua lần chạy này.
				}
				if (role == SemanticRole.NATIVE_TRANSLATION && !sameRole.isEmpty()) {
					// Vai trò bản dịch chỉ có một trường. Nếu đã gắn ở nơi khác thì giữ cấu hình cũ và ghi nhận xung đột.
					// Mỗi template chỉ được có một trường cho vai trò bản dịch từ.
					conflicts.add(template.getCode() + ":" + role);
					continue;
				}
				planned++;
				if (apply) {
					addHiddenBinding(template, attr, role);
					added++;
				}
			}
			if (apply) {
				templateRepository.save(template);
			}
		}
		return new Entry(schema.getId(), isDefault, true,
				conflicts.isEmpty() ? null : "skipped conflicting " + conflicts, added, planned);
	}

	private static void addHiddenBinding(Template template, SchemaAttribute attr, SemanticRole role) {
		int nextPosition = template.getElements().stream()
				.map(TemplateElement::getPosition)
				.filter(Objects::nonNull)
				.max(Comparator.naturalOrder())
				.orElse(-1) + 1;
		TemplateElement element = TemplateElement.builder()
				.position(nextPosition)
				.side(CardSide.BACK)
				.type(TemplateElementType.FIELD)
				.build();
		TemplateField field = TemplateField.builder()
				.element(element)
				.schemaAttribute(attr)
				.semanticRole(role)
				.fieldLabel(attr.getLabel())
				.hideIfEmpty(true)
				.hidden(true)
				.build();
		element.setField(field);
		template.addElement(element);
	}

	private static SchemaAttribute uniqueAttribute(List<SchemaAttributeGroup> groups, String groupName,
			String attributeName) {
		List<SchemaAttributeGroup> matchingGroups = groups.stream()
				.filter(g -> groupName.equals(g.getName()))
				.toList();
		if (matchingGroups.size() != 1) {
			return null;
		}
		List<SchemaAttribute> attrs = matchingGroups.get(0).getAttributes().stream()
				.filter(a -> attributeName.equals(a.getName()))
				.toList();
		if (attrs.size() != 1 || attrs.get(0).getDataType() != DataType.TEXT) {
			return null;
		}
		return attrs.get(0);
	}

	/**
	 * Schema cá nhân được xem là xuất phát từ mặc định khi các nhóm chuẩn có cùng tính lặp và các trường có cùng kiểu.
	 * Cho phép thêm trường riêng nhưng template phải thuộc bộ mã hệ thống. Trả lý do nếu không khớp.
	 */
	static String structuralMismatch(List<SchemaAttributeGroup> defGroups, List<SchemaAttributeGroup> groups,
			List<Template> templates) {
		if (templates.isEmpty()) {
			return "no templates";
		}
		for (Template t : templates) {
			if (!SYSTEM_TEMPLATE_CODES.contains(t.getCode())) {
				return "non-system template code " + t.getCode();
			}
		}
		for (SchemaAttributeGroup dg : defGroups) {
			List<SchemaAttributeGroup> same = groups.stream().filter(g -> dg.getName().equals(g.getName())).toList();
			if (same.size() != 1 || same.get(0).isMultiple() != dg.isMultiple()) {
				return "group " + dg.getName() + " missing, duplicated or different";
			}
			for (SchemaAttribute da : dg.getAttributes()) {
				List<SchemaAttribute> sameAttr = same.get(0).getAttributes().stream()
						.filter(a -> da.getName().equals(a.getName()))
						.toList();
				// Older personal copies predate these optional fields. Their quiz bindings are still valid.
				if (sameAttr.isEmpty() && "examples".equals(dg.getName())
						&& Set.of("pos", "definition").contains(da.getName())) {
					continue;
				}
				if (sameAttr.size() != 1 || sameAttr.get(0).getDataType() != da.getDataType()) {
					return "attribute " + dg.getName() + "." + da.getName() + " missing, duplicated or different";
				}
			}
		}
		return null;
	}
}

