package vn.ptit.snapvocab.config;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.ptit.snapvocab.vocab.config.SenseGroupMigration;
import vn.ptit.snapvocab.vocab.config.TranslationGroupMigration;
import org.springframework.transaction.annotation.Transactional;
import vn.ptit.snapvocab.security.AuthoritiesConstants;
import vn.ptit.snapvocab.user.domain.Authority;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.AuthorityRepository;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.vocab.config.SemanticBindingMigration;
import vn.ptit.snapvocab.vocab.domain.Schema;
import vn.ptit.snapvocab.vocab.domain.SchemaAttribute;
import vn.ptit.snapvocab.vocab.domain.SchemaAttributeGroup;
import vn.ptit.snapvocab.vocab.domain.Template;
import vn.ptit.snapvocab.vocab.domain.TemplateElement;
import vn.ptit.snapvocab.vocab.domain.TemplateField;
import vn.ptit.snapvocab.vocab.domain.enumeration.Alignment;
import vn.ptit.snapvocab.vocab.domain.enumeration.CardSide;
import vn.ptit.snapvocab.vocab.domain.enumeration.DataType;
import vn.ptit.snapvocab.vocab.domain.enumeration.SemanticRole;
import vn.ptit.snapvocab.vocab.domain.enumeration.TemplateElementType;
import vn.ptit.snapvocab.vocab.repository.SchemaRepository;
import vn.ptit.snapvocab.vocab.service.CollectionService;

@Component
@Slf4j
public class DataInitializer implements CommandLineRunner {

	private final AuthorityRepository authorityRepository;
	private final UserRepository userRepository;
	private final PasswordEncoder passwordEncoder;
	private final SchemaRepository schemaRepository;
	private final SemanticBindingMigration semanticBindingMigration;
	private final Environment environment;
	private final JdbcTemplate jdbc;

	public DataInitializer(AuthorityRepository authorityRepository,
			UserRepository userRepository,
			PasswordEncoder passwordEncoder,
			SchemaRepository schemaRepository,
			SemanticBindingMigration semanticBindingMigration,
			Environment environment, JdbcTemplate jdbc) {
		this.jdbc = jdbc;
		this.authorityRepository = authorityRepository;
		this.userRepository = userRepository;
		this.passwordEncoder = passwordEncoder;
		this.schemaRepository = schemaRepository;
		this.semanticBindingMigration = semanticBindingMigration;
		this.environment = environment;
	}

	/** Chuẩn bị quyền và dữ liệu schema mặc định khi ứng dụng khởi động, rồi bổ sung binding còn thiếu. */
	@Override
	@Transactional
	public void run(String... args) {
		createAuthorityIfNotFound(AuthoritiesConstants.ADMIN);
		createAuthorityIfNotFound(AuthoritiesConstants.USER);
		createAuthorityIfNotFound(AuthoritiesConstants.ANONYMOUS);

		// Chỉ profile dev tạo tài khoản admin dùng chung. Môi trường khác cấp ROLE_ADMIN cho tài khoản cá nhân.
		if (environment.acceptsProfiles(Profiles.of("dev"))) {
			createAdminUserIfNotFound();
		}
		createOrUpdateDefaultEnglishSchema();
		semanticBindingMigration.migrate();
		schemaRepository.flush();
		TranslationGroupMigration.migrate(jdbc);
		SenseGroupMigration.migrate(jdbc);
		// Backfill accounts that predate collection creation at registration. Never reset existing data here.
		jdbc.update("""
				INSERT INTO collections(name,translation,type,owner_id,created_at,updated_at)
				SELECT ?,?,'USER',u.id,NOW(6),NOW(6) FROM users u
				WHERE NOT EXISTS (SELECT 1 FROM collections c WHERE c.owner_id=u.id AND c.type='USER')
				""", CollectionService.DEFAULT_USER_COLLECTION_NAME, CollectionService.DEFAULT_USER_COLLECTION_TRANSLATION);
	}

	private void createAuthorityIfNotFound(String name) {
		if (!authorityRepository.existsById(name)) {
			Authority authority = new Authority();
			authority.setName(name);
			authorityRepository.save(authority);
			log.info("Created authority: {}", name);
		}
	}

	private void createAdminUserIfNotFound() {
		String adminEmail = "admin@snapvocab.com";
		if (userRepository.findOneByEmailIgnoreCase(adminEmail).isEmpty()) {
			Authority adminAuth = authorityRepository.findById(AuthoritiesConstants.ADMIN).orElseThrow();
			Authority userAuth = authorityRepository.findById(AuthoritiesConstants.USER).orElseThrow();

			User admin = User.builder()
					.email(adminEmail)
					.password(passwordEncoder.encode("admin"))
					.firstName("Admin")
					.activated(true)
					.authorities(Set.of(adminAuth, userAuth))
					.build();

			userRepository.save(admin);
			log.info("Created default admin user: {}", adminEmail);
		}
	}

	private void createOrUpdateDefaultEnglishSchema() {
		Schema schema = schemaRepository.findByCode("DEFAULT_ENGLISH").orElse(null);
		boolean isNew = false;
		if (schema == null) {
			schema = Schema.builder()
					.code("DEFAULT_ENGLISH")
					.isSystem(true)
					.name("Tiếng Anh Tiêu Chuẩn")
					.description(
							"Cấu trúc từ vựng tiếng Anh chuẩn gồm Từ, Phiên âm, Định nghĩa, Ví dụ, Âm thanh và Hình ảnh")
					.attributeGroups(new LinkedHashSet<>())
					.templates(new ArrayList<>())
					.build();
			isNew = true;
		}

		SchemaAttributeGroup mainGroup = findOrCreateGroup(schema, "main", "Thông tin chính", (short) 0, false);
		SchemaAttribute wordAttr = findOrCreateAttribute(mainGroup, "word", "Từ vựng", DataType.TEXT, true, (short) 0);
		SchemaAttribute phoneticAttr = findOrCreateAttribute(mainGroup, "phonetic", "Phiên âm", DataType.TEXT, false, (short) 1);
		// Only older installations have a standalone translation field. The migrations below
		// retain its ID and move its rows into examples after the JPA changes are flushed.
		SchemaAttribute translationAttr = schema.getAttributeGroups().stream()
				.filter(g -> "translations".equals(g.getName()) || "main".equals(g.getName()))
				.flatMap(g -> g.getAttributes().stream()).filter(a -> "translation".equals(a.getName()))
				.findFirst().orElse(null);
		SchemaAttribute levelAttr = findOrCreateAttribute(mainGroup, "level", "Cấp độ", DataType.TEXT, false, (short) 3);
		SchemaAttribute defTranslationAttr = findOrCreateAttribute(mainGroup, "definition_translation", "Dịch định nghĩa", DataType.TEXT, false, (short) 4);
		SchemaAttribute definitionAttr = findOrCreateAttribute(mainGroup, "definition", "Định nghĩa tiếng Anh", DataType.TEXT, false, (short) 5);
		SchemaAttribute audioAttr = findOrCreateAttribute(mainGroup, "audio", "Phát âm", DataType.AUDIO, false, (short) 6);

		SchemaAttributeGroup meaningGroup = findOrCreateGroup(schema, "meaning", "Ý nghĩa & Ví dụ", (short) 1, false);
		SchemaAttribute meaningAttr = findOrCreateAttribute(meaningGroup, "meaning", "Giải nghĩa", DataType.TEXT, false, (short) 0);
		SchemaAttribute exampleAttr = findOrCreateAttribute(meaningGroup, "example", "Ví dụ", DataType.TEXT, false, (short) 1);
		SchemaAttribute imageAttr = findOrCreateAttribute(meaningGroup, "image", "Hình ảnh minh họa", DataType.IMAGE, false, (short) 2);

		// Keep existing group/attribute IDs so older example rows and their translations remain readable.
		SchemaAttributeGroup examplesGroup = findOrCreateGroup(schema, "examples", "Nghĩa và ví dụ", (short) 2, true);
		if ("Ví dụ câu".equals(examplesGroup.getLabel())) {
			examplesGroup.setLabel("Nghĩa và ví dụ");
		}
		SchemaAttribute pos = findOrCreateAttribute(examplesGroup, "pos", "Từ loại", DataType.TEXT, false, (short) 0);
		SchemaAttribute sense = findOrCreateAttribute(examplesGroup, "definition", "Định nghĩa", DataType.TEXT, false, (short) 1);
		SchemaAttribute contentAttr = findOrCreateAttribute(examplesGroup, "content", "Nội dung ví dụ", DataType.TEXT, false, (short) 2);
		SchemaAttribute exTranslationAttr = findOrCreateAttribute(examplesGroup, "translation", "Dịch câu ví dụ", DataType.TEXT, false, (short) 3);
		contentAttr.setRequired(false);
		boolean unified = translationAttr == null;
		if (unified) {
			translationAttr = findOrCreateAttribute(examplesGroup, "native_translation", "Nghĩa tiếng Việt",
					DataType.TEXT, false, (short) 0);
		}
		int offset = unified ? 1 : 0;
		pos.setPosition((short) offset);
		sense.setPosition((short) (offset + 1));
		contentAttr.setPosition((short) (offset + 2));
		exTranslationAttr.setPosition((short) (offset + 3));

		// =========================================================================
		// Template 1: STANDARD (Thẻ Chuẩn: Chữ -> Nghĩa)
		// =========================================================================
		if (!hasTemplate(schema, "STANDARD")) {
			Template standardTemplate = Template.builder()
					.schema(schema)
					.code("STANDARD")
					.name("Thẻ Chuẩn (Chữ -> Nghĩa)")
					.isDefault(true)
					.elements(new ArrayList<>())
					.build();

			// Mặt trước.
			standardTemplate.addElement(
					TemplateElement.builder().position(0).side(CardSide.FRONT)
							.type(TemplateElementType.SECTION_BREAK).sectionLabel("Thông tin chính").repeatable(false).build());
			standardTemplate.addElement(
					createFieldElement(1, CardSide.FRONT, wordAttr, SemanticRole.TARGET_WORD, "Từ vựng", false, false, 32,
							Alignment.CENTER, "#0F172A"));
			standardTemplate.addElement(
					createFieldElement(2, CardSide.FRONT, phoneticAttr, SemanticRole.PHONETIC, "Phiên âm", true, true, 18, Alignment.CENTER,
							"#0284C7"));
			standardTemplate.addElement(
					createFieldElement(3, CardSide.FRONT, levelAttr, null, "Cấp độ", true, false, 12,
							Alignment.CENTER, "#15803D"));

			// Mặt sau.
			standardTemplate.addElement(
					TemplateElement.builder().position(4).side(CardSide.BACK)
							.type(TemplateElementType.SECTION_BREAK).sectionLabel("Giải nghĩa").repeatable(false).build());
			standardTemplate.addElement(
					createFieldElement(5, CardSide.BACK, translationAttr, SemanticRole.NATIVE_TRANSLATION, "Bản dịch tiếng Việt", false, false, 24,
							Alignment.CENTER, "#15803D"));
			standardTemplate.addElement(
					createFieldElement(6, CardSide.BACK, definitionAttr, SemanticRole.DEFINITION, "Định nghĩa tiếng Anh", true, false,
							15, Alignment.LEFT, "#334155"));
			standardTemplate.addElement(
					createFieldElement(7, CardSide.BACK, defTranslationAttr, null, "Dịch định nghĩa", true, false,
							14, Alignment.LEFT, "#64748B"));
			standardTemplate.addElement(
					createFieldElement(8, CardSide.BACK, imageAttr, SemanticRole.IMAGE, "Hình ảnh", true, false, null,
							Alignment.CENTER, null));

			standardTemplate.addElement(
					TemplateElement.builder().position(9).side(CardSide.BACK)
							.type(TemplateElementType.SECTION_BREAK).sectionLabel("Ví dụ & Ngữ cảnh").repeatable(true).build());
			standardTemplate.addElement(
					createFieldElement(10, CardSide.BACK, contentAttr, SemanticRole.EXAMPLE_SENTENCE, "Câu ví dụ", false, false,
							15, Alignment.LEFT, "#1E293B"));
			standardTemplate.addElement(
					createFieldElement(11, CardSide.BACK, exTranslationAttr, null /* Bản dịch câu ví dụ không mang vai trò bản dịch của từ. */, "Dịch câu ví dụ", true, false,
							14, Alignment.LEFT, "#64748B"));

			schema.getTemplates().add(standardTemplate);
		}

		// =========================================================================
		// Template 2: LISTENING (Luyện Nghe: Âm thanh -> Chữ)
		// =========================================================================
		if (!hasTemplate(schema, "LISTENING")) {
			Template listeningTemplate = Template.builder()
					.schema(schema)
					.code("LISTENING")
					.name("Luyện Nghe (Âm thanh -> Chữ)")
					.isDefault(false)
					.elements(new ArrayList<>())
					.build();

			// Mặt trước.
			listeningTemplate.addElement(
					TemplateElement.builder().position(0).side(CardSide.FRONT)
							.type(TemplateElementType.SECTION_BREAK).sectionLabel("Luyện nghe").repeatable(false).build());
			listeningTemplate.addElement(
					createFieldElement(1, CardSide.FRONT, audioAttr, SemanticRole.AUDIO, "Nghe phát âm", false, true, 32,
							Alignment.CENTER, null));

			// Mặt sau.
			listeningTemplate.addElement(
					TemplateElement.builder().position(2).side(CardSide.BACK)
							.type(TemplateElementType.SECTION_BREAK).sectionLabel("Từ vựng & Giải nghĩa").repeatable(false).build());
			listeningTemplate.addElement(
					createFieldElement(3, CardSide.BACK, wordAttr, SemanticRole.TARGET_WORD, "Từ vựng", false, true, 24,
							Alignment.CENTER, "#0F172A"));
			listeningTemplate.addElement(
					createFieldElement(4, CardSide.BACK, phoneticAttr, SemanticRole.PHONETIC, "Phiên âm", true, true, 16, Alignment.CENTER,
							"#0284C7"));
			listeningTemplate.addElement(
					createFieldElement(5, CardSide.BACK, translationAttr, SemanticRole.NATIVE_TRANSLATION, "Bản dịch tiếng Việt", false, false, 18,
							Alignment.LEFT, "#15803D"));
			listeningTemplate.addElement(
					createFieldElement(6, CardSide.BACK, definitionAttr, SemanticRole.DEFINITION, "Định nghĩa tiếng Anh", true, false, 15,
							Alignment.LEFT, "#334155"));
			listeningTemplate.addElement(
					createFieldElement(7, CardSide.BACK, defTranslationAttr, null, "Dịch định nghĩa", true, false, 14,
							Alignment.LEFT, "#64748B"));

			listeningTemplate.addElement(
					TemplateElement.builder().position(8).side(CardSide.BACK)
							.type(TemplateElementType.SECTION_BREAK).sectionLabel("Ví dụ & Ngữ cảnh").repeatable(true).build());
			listeningTemplate.addElement(
					createFieldElement(9, CardSide.BACK, contentAttr, SemanticRole.EXAMPLE_SENTENCE, "Câu ví dụ", false, false,
							15, Alignment.LEFT, "#1E293B"));
			listeningTemplate.addElement(
					createFieldElement(10, CardSide.BACK, exTranslationAttr, null /* Bản dịch câu ví dụ không mang vai trò bản dịch của từ. */, "Dịch câu ví dụ", true, false,
							14, Alignment.LEFT, "#64748B"));

			schema.getTemplates().add(listeningTemplate);
		}

		// =========================================================================
		// Template 3: REVERSE (Đảo Mặt Thẻ: Nghĩa -> Đoán từ)
		// =========================================================================
		if (!hasTemplate(schema, "REVERSE")) {
			Template reverseTemplate = Template.builder()
					.schema(schema)
					.code("REVERSE")
					.name("Đảo Mặt Thẻ (Nghĩa -> Đoán từ)")
					.isDefault(false)
					.elements(new ArrayList<>())
					.build();

			// Mặt trước.
			reverseTemplate.addElement(
					TemplateElement.builder().position(0).side(CardSide.FRONT)
							.type(TemplateElementType.SECTION_BREAK).sectionLabel("Giải nghĩa").repeatable(false).build());
			reverseTemplate.addElement(
					createFieldElement(1, CardSide.FRONT, translationAttr, SemanticRole.NATIVE_TRANSLATION, "Bản dịch tiếng Việt", false, false, 22,
							Alignment.CENTER, "#15803D"));
			reverseTemplate.addElement(
					createFieldElement(2, CardSide.FRONT, definitionAttr, SemanticRole.DEFINITION, "Định nghĩa tiếng Anh", true, false, 16,
							Alignment.CENTER, "#334155"));
			reverseTemplate.addElement(
					createFieldElement(3, CardSide.FRONT, defTranslationAttr, null, "Dịch định nghĩa", true, false, 14,
							Alignment.CENTER, "#64748B"));
			reverseTemplate.addElement(
					createFieldElement(4, CardSide.FRONT, imageAttr, SemanticRole.IMAGE, "Hình ảnh", true, false, null,
							Alignment.CENTER, null));

			// Mặt sau.
			reverseTemplate.addElement(
					TemplateElement.builder().position(5).side(CardSide.BACK)
							.type(TemplateElementType.SECTION_BREAK).sectionLabel("Từ vựng").repeatable(false).build());
			reverseTemplate.addElement(
					createFieldElement(6, CardSide.BACK, wordAttr, SemanticRole.TARGET_WORD, "Từ vựng", false, true, 24,
							Alignment.CENTER, "#0F172A"));
			reverseTemplate.addElement(
					createFieldElement(7, CardSide.BACK, phoneticAttr, SemanticRole.PHONETIC, "Phiên âm", true, true, 16, Alignment.CENTER,
							"#0284C7"));

			reverseTemplate.addElement(
					TemplateElement.builder().position(8).side(CardSide.BACK)
							.type(TemplateElementType.SECTION_BREAK).sectionLabel("Ví dụ & Ngữ cảnh").repeatable(true).build());
			reverseTemplate.addElement(
					createFieldElement(9, CardSide.BACK, contentAttr, SemanticRole.EXAMPLE_SENTENCE, "Câu ví dụ", false, false,
							15, Alignment.LEFT, "#1E293B"));
			reverseTemplate.addElement(
					createFieldElement(10, CardSide.BACK, exTranslationAttr, null /* Bản dịch câu ví dụ không mang vai trò bản dịch của từ. */, "Dịch câu ví dụ", true, false,
							14, Alignment.LEFT, "#64748B"));

			schema.getTemplates().add(reverseTemplate);
		}

		for (Template template : schema.getTemplates()) {
			if (template.getCode() != null && Set.of("STANDARD", "LISTENING", "REVERSE").contains(template.getCode())) {
				upgradeExampleSection(template, Set.of(definitionAttr, meaningAttr), pos, sense, contentAttr, exTranslationAttr);
				if (unified && template.getId() == null) {
					placeTranslation(template, translationAttr);
				}
			}
		}
		schemaRepository.save(schema);
		log.info("{} DEFAULT_ENGLISH system schema.", isNew ? "Created" : "Synchronized");
	}

	/** New templates have a single repeating section. Reverse cards still ask for the word on the front. */
	private void placeTranslation(Template template, SchemaAttribute translation) {
		var elements = template.getElements();
		var nativeField = elements.stream().filter(e -> e.getField() != null
				&& e.getField().getSchemaAttribute() == translation).findFirst().orElseThrow();
		nativeField.getField().setHideIfEmpty(true);
		nativeField.getField().setFieldLabel("Nghĩa tiếng Việt");
		if (nativeField.getSide() == CardSide.FRONT) {
			elements.get(0).setRepeatable(true);
			elements.get(0).setSectionLabel(null);
			elements.add(2, TemplateElement.builder().template(template).side(CardSide.FRONT)
					.type(TemplateElementType.SECTION_BREAK).repeatable(false).build());
		} else {
			elements.remove(nativeField);
			var section = elements.stream().filter(e -> e.getType() == TemplateElementType.SECTION_BREAK
					&& Boolean.TRUE.equals(e.getRepeatable())).findFirst().orElseThrow();
			elements.add(elements.indexOf(section) + 1, nativeField);
		}
		for (int i = 0; i < elements.size(); i++) elements.get(i).setPosition(i);
	}

	/** Only upgrade the original final repeating section. Leave redesigned layouts untouched. */
	private void upgradeExampleSection(Template template, Set<SchemaAttribute> legacyDefinitions, SchemaAttribute pos,
			SchemaAttribute sense, SchemaAttribute example, SchemaAttribute translation) {
		var elements = template.getElements().stream()
				.sorted(Comparator.comparing(TemplateElement::getPosition)).toList();
		int n = elements.size();
		if (n < 3 || elements.stream().anyMatch(e -> e.getField() != null
				&& e.getField().getSchemaAttribute() == sense)) {
			return;
		}
		TemplateElement section = elements.get(n - 3);
		if (n >= 4 && section.getField() != null
				&& section.getField().getSemanticRole() == SemanticRole.NATIVE_TRANSLATION) {
			section = elements.get(n - 4);
		}
		TemplateElement sentence = elements.get(n - 2);
		TemplateElement translated = elements.get(n - 1);
		if (section.getType() != TemplateElementType.SECTION_BREAK || !Boolean.TRUE.equals(section.getRepeatable())
				|| sentence.getField() == null || sentence.getField().getSchemaAttribute() != example
				|| translated.getField() == null || translated.getField().getSchemaAttribute() != translation
				|| translated.getPosition() != sentence.getPosition() + 1) {
			return;
		}
		// Keep the old single definition visible for previously saved cards, but fill only the repeated field.
		for (TemplateElement element : elements) {
			TemplateField field = element.getField();
			if (field != null && legacyDefinitions.contains(field.getSchemaAttribute())
					&& field.getSemanticRole() == SemanticRole.DEFINITION) {
				// Early installations required meaning.meaning instead of using main.definition.
				field.getSchemaAttribute().setRequired(false);
				field.setHideIfEmpty(true);
				field.setSemanticRole(null);
			}
		}
		section.setSectionLabel("Nghĩa và ví dụ");
		sentence.getField().setHideIfEmpty(true);
		int start = sentence.getPosition();
		sentence.setPosition(start + 2);
		translated.setPosition(start + 3);
		if (template.getId() != null) {
			// Free the unique (template_id, position) slots before Hibernate inserts the new fields.
			template.setVersion(template.getVersion() + 1);
			schemaRepository.flush();
		}
		template.addElement(createFieldElement(start, section.getSide(), pos, SemanticRole.PART_OF_SPEECH,
				"Từ loại", true, false, 14, Alignment.LEFT, "#64748B"));
		template.addElement(createFieldElement(start + 1, section.getSide(), sense, SemanticRole.DEFINITION,
				"Định nghĩa", true, false, 16, Alignment.LEFT, "#334155"));
		template.getElements().sort(Comparator.comparing(TemplateElement::getPosition));
	}

	private boolean hasTemplate(Schema schema, String code) {
		for (Template t : schema.getTemplates()) {
			if (code.equalsIgnoreCase(t.getCode())) {
				return true;
			}
		}
		return false;
	}

	private SchemaAttributeGroup findOrCreateGroup(Schema schema, String name, String label, short position, boolean multiple) {
		for (SchemaAttributeGroup group : schema.getAttributeGroups()) {
			if (name.equalsIgnoreCase(group.getName())) {
				return group;
			}
		}
		SchemaAttributeGroup newGroup = SchemaAttributeGroup.builder()
				.schema(schema)
				.name(name)
				.label(label)
				.position(position)
				.multiple(multiple)
				.attributes(new ArrayList<>())
				.build();
		schema.getAttributeGroups().add(newGroup);
		return newGroup;
	}

	private SchemaAttribute findOrCreateAttribute(SchemaAttributeGroup group, String name, String label, DataType dataType, boolean required, short position) {
		for (SchemaAttribute attr : group.getAttributes()) {
			if (name.equalsIgnoreCase(attr.getName())) {
				return attr;
			}
		}
		SchemaAttribute newAttr = SchemaAttribute.builder()
				.group(group)
				.name(name)
				.label(label)
				.dataType(dataType)
				.required(required)
				.position(position)
				.build();
		group.getAttributes().add(newAttr);
		return newAttr;
	}

	private TemplateElement createFieldElement(int position, CardSide side,
			SchemaAttribute attr, SemanticRole role, String label, boolean hideIfEmpty, boolean audioAction,
			Integer fontSize, Alignment alignment, String color) {
		TemplateElement element = TemplateElement.builder()
				.position(position)
				.side(side)
				.type(TemplateElementType.FIELD)
				.build();

		TemplateField field = TemplateField.builder()
				.element(element)
				.schemaAttribute(attr)
				.semanticRole(role)
				.fieldLabel(label)
				.hideIfEmpty(hideIfEmpty)
				.audioAction(audioAction)
				.fontSize(fontSize)
				.alignment(alignment)
				.color(color)
				.build();

		element.setField(field);
		return element;
	}
}
