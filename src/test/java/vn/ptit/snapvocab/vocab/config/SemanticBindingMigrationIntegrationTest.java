package vn.ptit.snapvocab.vocab.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.beans.factory.annotation.Autowired;
import vn.ptit.snapvocab.vocab.config.SemanticBindingMigration.Entry;
import vn.ptit.snapvocab.vocab.config.SemanticBindingMigration.ForkMode;
import vn.ptit.snapvocab.vocab.domain.Schema;
import vn.ptit.snapvocab.vocab.domain.SchemaAttribute;
import vn.ptit.snapvocab.vocab.domain.SchemaAttributeGroup;
import vn.ptit.snapvocab.vocab.domain.Template;
import vn.ptit.snapvocab.vocab.domain.TemplateElement;
import vn.ptit.snapvocab.vocab.domain.TemplateField;
import vn.ptit.snapvocab.vocab.domain.enumeration.CardSide;
import vn.ptit.snapvocab.vocab.domain.enumeration.SemanticRole;
import vn.ptit.snapvocab.vocab.domain.enumeration.TemplateElementType;
import vn.ptit.snapvocab.vocab.domain.mapper.TemplateMapper;
import vn.ptit.snapvocab.config.DataInitializer;
import vn.ptit.snapvocab.quiz.support.QuizIntegrationTestBase;

class SemanticBindingMigrationIntegrationTest extends QuizIntegrationTestBase {

	@Autowired
	private SemanticBindingMigration migration;
	@Autowired
	private DataInitializer dataInitializer;

	private final List<Long> createdSchemas = new ArrayList<>();

	@AfterEach
	void dropCreatedSchemas() {
		var jdbc = jdbc();
		for (Long id : createdSchemas) {
			jdbc.update("DELETE tf FROM template_fields tf JOIN template_elements te ON te.id = tf.element_id "
					+ "JOIN templates t ON t.id = te.template_id WHERE t.schema_id = ?", id);
			jdbc.update("DELETE te FROM template_elements te JOIN templates t ON t.id = te.template_id "
					+ "WHERE t.schema_id = ?", id);
			jdbc.update("DELETE FROM templates WHERE schema_id = ?", id);
			jdbc.update("DELETE sa FROM schema_attributes sa JOIN schema_attribute_groups g ON g.id = sa.group_id "
					+ "WHERE g.schema_id = ?", id);
			jdbc.update("DELETE FROM schema_attribute_groups WHERE schema_id = ?", id);
			jdbc.update("DELETE FROM `schemas` WHERE id = ?", id);
		}
	}

	/** Role → "group.attribute" of the hidden fields, per template code. */
	private Map<String, List<String>> hiddenBindings(Long schemaId) {
		return bindings(schemaId, TemplateField::isHidden);
	}

	/** Role → "group.attribute" of the fields matching {@code filter}, per template code. */
	private Map<String, List<String>> bindings(Long schemaId, java.util.function.Predicate<TemplateField> filter) {
		return tx().execute(s -> {
			Map<String, List<String>> result = new java.util.TreeMap<>();
			for (Template t : templateRepository.findBySchemaId(schemaId)) {
				result.put(t.getCode(), t.getElements().stream()
						.map(TemplateElement::getField)
						.filter(f -> f != null && filter.test(f))
						.map(f -> f.getSemanticRole() + "=" + f.getSchemaAttribute().getGroup().getName() + "."
								+ f.getSchemaAttribute().getName())
						.sorted()
						.toList());
			}
			return result;
		});
	}

	/** Everything a client sees: visible elements with their field role/attribute/styling. */
	private List<String> visibleSnapshot(Long schemaId) {
		return tx().execute(s -> {
			List<String> result = new ArrayList<>();
			for (Template t : templateRepository.findBySchemaId(schemaId)) {
				for (TemplateElement e : t.getElements()) {
					TemplateField f = e.getField();
					if (f != null && f.isHidden()) {
						continue;
					}
					result.add(t.getCode() + "|" + e.getPosition() + "|" + e.getSide() + "|" + e.getType() + "|"
							+ (f == null ? "-" : f.getSchemaAttribute().getId() + ":" + f.getSemanticRole() + ":"
									+ f.getFieldLabel() + ":" + f.isHideIfEmpty() + ":" + f.getFontSize()));
				}
			}
			return result;
		});
	}

	@Test
	void defaultTemplatesBindQuizRolesOnVisibleFieldsSoStartupAddsNoHiddenBinding() {
		// Seed binds the Quiz roles on visible fields; the migration only backfills older data.
		List<String> expected = List.of("EXAMPLE_SENTENCE=examples.content", "NATIVE_TRANSLATION=examples.native_translation");
		assertThat(bindings(defaultSchema().getId(), f -> f.getSemanticRole() == SemanticRole.NATIVE_TRANSLATION
				|| f.getSemanticRole() == SemanticRole.EXAMPLE_SENTENCE))
				.containsOnlyKeys("STANDARD", "LISTENING", "REVERSE")
				.allSatisfy((code, bindings) -> assertThat(bindings).isEqualTo(expected));

		Integer hiddenRows = jdbc().queryForObject("SELECT COUNT(*) FROM template_fields WHERE hidden = 1", Integer.class);
		assertThat(hiddenRows).isZero();
	}

	@Test
	void migrationAndInitializerAreIdempotentAndLeaveVisibleFieldsUntouched() throws Exception {
		Long schemaId = defaultSchema().getId();
		List<String> visibleBefore = visibleSnapshot(schemaId);
		Map<String, List<String>> hiddenBefore = hiddenBindings(schemaId);

		List<Entry> report = migration.migrate(ForkMode.APPLY);
		dataInitializer.run();

		assertThat(report.get(0).defaultSchema()).isTrue();
		assertThat(report.get(0).bindingsAdded()).isZero();
		assertThat(report.get(0).bindingsPlanned()).isZero();
		assertThat(visibleSnapshot(schemaId)).isEqualTo(visibleBefore);
		assertThat(hiddenBindings(schemaId)).isEqualTo(hiddenBefore);
	}

	@Test
	void visibleFieldCountIncludesRepeatedDefinitionAndPartOfSpeech() {
		Map<String, Long> visibleFields = tx().execute(s -> {
			Map<String, Long> counts = new java.util.TreeMap<>();
			for (Template t : templateRepository.findBySchemaId(defaultSchema().getId())) {
				counts.put(t.getCode(), t.getElements().stream()
						.filter(e -> e.getField() != null && !e.getField().isHidden()).count());
			}
			return counts;
		});
		assertThat(visibleFields).containsExactlyInAnyOrderEntriesOf(Map.of("STANDARD", 11L, "LISTENING", 10L, "REVERSE", 10L));
	}

	@Test
	void clientTemplateDtoShowsVisibleRolesButNeverHiddenFields() {
		TemplateMapper mapper = Mappers.getMapper(TemplateMapper.class);
		tx().executeWithoutResult(s -> {
			for (Template t : templateRepository.findBySchemaId(defaultSchema().getId())) {
				var elements = mapper.toDto(t).getElements();
				// Clients resolve card data by role, so the single visible NATIVE_TRANSLATION is sent.
				assertThat(elements)
						.filteredOn(e -> e.getType() == TemplateElementType.FIELD
								&& e.getField().getSemanticRole() == SemanticRole.NATIVE_TRANSLATION)
						.hasSize(1);
				assertThat(elements)
						.allSatisfy(e -> {
							if (e.getType() == TemplateElementType.FIELD) {
								assertThat(e.getField()).isNotNull();
							}
						})
						.hasSize((int) t.getElements().stream()
								.filter(e -> e.getField() == null || !e.getField().isHidden()).count());
			}
		});
	}

	@Test
	void derivedForkIsOnlyReportedByDefaultAndMigratedOnApply() {
		Long forkId = createForkLikeSchema(true);

		Entry reported = entryFor(migration.migrate(ForkMode.REPORT), forkId);
		assertThat(reported.eligible()).isTrue();
		assertThat(reported.bindingsPlanned()).isEqualTo(2);
		assertThat(reported.bindingsAdded()).isZero();
		assertThat(hiddenBindings(forkId).get("STANDARD")).isEmpty();

		Entry applied = entryFor(migration.migrate(ForkMode.APPLY), forkId);
		assertThat(applied.bindingsAdded()).isEqualTo(2);
		assertThat(hiddenBindings(forkId).get("STANDARD"))
				.containsExactly("EXAMPLE_SENTENCE=examples.content", "NATIVE_TRANSLATION=examples.native_translation");

		Entry again = entryFor(migration.migrate(ForkMode.APPLY), forkId);
		assertThat(again.bindingsAdded()).isZero();
		assertThat(again.bindingsPlanned()).isZero();
	}

	@Test
	void unrelatedCustomSchemaIsNeverTouched() {
		Long customId = createForkLikeSchema(false);

		Entry entry = entryFor(migration.migrate(ForkMode.APPLY), customId);

		assertThat(entry.eligible()).isFalse();
		assertThat(entry.reason()).contains("group");
		assertThat(hiddenBindings(customId).get("STANDARD")).isEmpty();
	}

	private static Entry entryFor(List<Entry> report, Long schemaId) {
		return report.stream().filter(e -> e.schemaId().equals(schemaId)).findFirst().orElseThrow();
	}

	/**
	 * A user schema with a STANDARD template and no hidden bindings, like a fork taken before the
	 * migration existed. {@code derived=false} renames a group so it no longer matches DEFAULT_ENGLISH.
	 */
	private Long createForkLikeSchema(boolean derived) {
		Long id = tx().execute(s -> {
			Schema fork = Schema.builder().name("IT fork " + derived).code(null).isSystem(false)
					.attributeGroups(new LinkedHashSet<>()).templates(new ArrayList<>()).build();
			List<SchemaAttribute> word = new ArrayList<>();
			for (SchemaAttributeGroup g : groupRepository.findBySchemaIdWithAttributes(defaultSchema().getId())) {
				SchemaAttributeGroup copy = SchemaAttributeGroup.builder().schema(fork)
						.name(derived || !g.getName().equals("main") ? g.getName() : "core")
						.label(g.getLabel()).multiple(g.isMultiple()).position(g.getPosition())
						.attributes(new ArrayList<>()).build();
				for (SchemaAttribute a : g.getAttributes()) {
					// Simulate a personal copy made before repeatable definitions were introduced.
					if ("examples".equals(g.getName()) && List.of("pos", "definition").contains(a.getName())) {
						continue;
					}
					SchemaAttribute attr = SchemaAttribute.builder().group(copy).name(a.getName()).label(a.getLabel())
							.dataType(a.getDataType()).required(a.isRequired()).position(a.getPosition()).build();
					copy.getAttributes().add(attr);
					if (a.getName().equals("word")) {
						word.add(attr);
					}
				}
				fork.getAttributeGroups().add(copy);
			}
			Template standard = Template.builder().schema(fork).code("STANDARD").name("Standard").isDefault(true)
					.elements(new ArrayList<>()).build();
			TemplateElement element = TemplateElement.builder().position(0).side(CardSide.FRONT)
					.type(TemplateElementType.FIELD).build();
			element.setField(TemplateField.builder().element(element).schemaAttribute(word.get(0))
					.semanticRole(SemanticRole.TARGET_WORD).build());
			standard.addElement(element);
			fork.getTemplates().add(standard);
			return schemaRepository.save(fork).getId();
		});
		createdSchemas.add(id);
		return id;
	}

	@Test
	void migratesLegacyTranslationsWithoutPairingUnrelatedExampleRows() {
		var topic = newTopic("STANDARD");
		addItem(topic, "bank", "ngân hàng", "The river bank.");
		tx().executeWithoutResult(status -> {
			var db = jdbc();
			long schema = topic.getSchema().getId();
			db.update("""
					INSERT INTO schema_attribute_groups(schema_id,name,label,multiple,position,created_at,updated_at)
					VALUES (?,'translations','Nghĩa tiếng Việt',1,1,NOW(6),NOW(6))
					""", schema);
			long group = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
			long senses = db.queryForObject("SELECT id FROM schema_attribute_groups WHERE schema_id=? AND name='examples'", Long.class, schema);
			long attr = db.queryForObject("SELECT id FROM schema_attributes WHERE group_id=? AND name='native_translation'", Long.class, senses);
			db.update("UPDATE schema_attributes SET group_id=?,name='translation' WHERE id=?", group, attr);
			db.update("UPDATE topic_item_attribute_groups SET group_definition_id=? WHERE group_definition_id=? AND position=1", group, senses);
			db.update("UPDATE topic_item_attribute_groups SET position=1 WHERE group_definition_id=?", senses);
			long template = topic.getActiveTemplate().getId();
			db.update("UPDATE template_elements SET position=position+2 WHERE template_id=? AND position>=4 ORDER BY position DESC", template);
			db.update("INSERT INTO template_elements(template_id,position,side,type,repeatable,section_label) VALUES (?,4,'BACK','SECTION_BREAK',1,'Nghĩa tiếng Việt')", template);
			db.update("UPDATE template_elements SET position=5 WHERE template_id=? AND id IN (SELECT element_id FROM template_fields WHERE schema_attribute_id=?)", template, attr);
			var ids = db.queryForList("SELECT id FROM topic_item_attribute_values ORDER BY id", Long.class);
			SenseGroupMigration.migrate(db);
			SenseGroupMigration.migrate(db);
			assertThat(db.queryForList("SELECT id FROM topic_item_attribute_values ORDER BY id", Long.class)).isEqualTo(ids);
			assertThat(db.queryForObject("SELECT COUNT(*) FROM schema_attribute_groups WHERE id=?", Integer.class, group)).isZero();
			assertThat(db.queryForObject("SELECT COUNT(*) FROM template_elements WHERE template_id=? AND section_label='Nghĩa tiếng Việt'", Integer.class, template)).isZero();
			assertThat(db.queryForList("SELECT position FROM topic_item_attribute_groups WHERE group_definition_id=? ORDER BY position", Integer.class, senses)).containsExactly(1, 2);
			assertThat(db.queryForObject("SELECT name FROM schema_attributes WHERE id=? AND group_id=?", String.class, attr, senses)).isEqualTo("native_translation");
			status.setRollbackOnly();
		});
	}
}
