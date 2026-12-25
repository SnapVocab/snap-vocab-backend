package vn.ptit.snapvocab.vocab.config;

import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Consolidate the default layout and its personal copies in the initializer transaction. */
@Slf4j
public final class SenseGroupMigration {
	private SenseGroupMigration() {}

	private record Source(long schema, long oldGroup, long senses, long attribute) {}
	private record Element(long id, String type, String side, String label, Long attribute, Long group) {}

	public static void migrate(JdbcTemplate db) {
		if (!TransactionSynchronizationManager.isActualTransactionActive()) {
			throw new IllegalStateException("Sense migration requires a transaction");
		}
		List<Source> sources = db.query("""
				SELECT s.id,g.id,x.id,a.id FROM `schemas` s
				JOIN schema_attribute_groups g ON g.schema_id=s.id AND g.name='translations' AND g.multiple=1
				JOIN schema_attributes a ON a.group_id=g.id AND a.name='translation' AND a.data_type='TEXT'
				JOIN schema_attribute_groups x ON x.schema_id=s.id AND x.name='examples' AND x.multiple=1
				WHERE (s.code='DEFAULT_ENGLISH' OR (s.is_system=0 AND (s.code IS NULL OR s.code LIKE 'CUSTOM%')))
				  AND EXISTS (SELECT 1 FROM schema_attributes z WHERE z.group_id=x.id AND z.name='content')
				  AND NOT EXISTS (SELECT 1 FROM schema_attributes z WHERE z.group_id=g.id AND z.id<>a.id)
				  AND NOT EXISTS (SELECT 1 FROM schema_attributes z WHERE z.group_id=x.id AND z.name='native_translation')
				  AND NOT EXISTS (SELECT 1 FROM schema_attributes z WHERE z.group_id=x.id AND z.required=1 AND z.name<>'content')
				ORDER BY s.id FOR UPDATE
				""", (rs, n) -> new Source(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4)));
		for (Source source : sources) {
			for (long template : db.queryForList("SELECT id FROM templates WHERE schema_id=?", Long.class, source.schema)) {
				mergeLayout(db, source, template);
			}
			// Translation rows have no sense ID. Append them instead of guessing a pairing by position.
			// Reuse instance and attribute IDs, so no value or template binding needs to be recreated.
			long before = count(db, source.oldGroup);
			long existing = count(db, source.senses);
			int moved = db.update("""
					UPDATE topic_item_attribute_groups g
					LEFT JOIN (SELECT topic_item_id,MAX(position) AS last_pos FROM topic_item_attribute_groups
					           WHERE group_definition_id=? GROUP BY topic_item_id) x ON x.topic_item_id=g.topic_item_id
					SET g.position=g.position+COALESCE(x.last_pos,0), g.group_definition_id=?
					WHERE g.group_definition_id=?
					""", source.senses, source.senses, source.oldGroup);
			if (moved != before || count(db, source.senses) != existing + before) {
				throw new IllegalStateException("Sense row count mismatch for schema " + source.schema);
			}
			db.update("UPDATE schema_attributes SET required=0 WHERE group_id=? AND name='content'", source.senses);
			db.update("UPDATE schema_attributes SET position=position+1 WHERE group_id=?", source.senses);
			db.update("""
					UPDATE template_fields f JOIN template_elements e ON e.id=f.element_id
					JOIN templates t ON e.template_id=t.id JOIN schema_attributes a ON f.schema_attribute_id=a.id
					SET f.hide_if_empty=1 WHERE t.schema_id=? AND a.group_id=? AND a.name='content'
					""", source.schema, source.senses);
			db.update("""
					UPDATE template_elements e JOIN templates t ON t.id=e.template_id
					SET e.section_label='Nghĩa và ví dụ' WHERE t.schema_id=? AND e.repeatable=1
					AND e.section_label IN ('Ví dụ & Ngữ cảnh','Ví dụ câu')
					""", source.schema);
			int changed = db.update("""
					UPDATE schema_attributes SET group_id=?,name='native_translation',label='Nghĩa tiếng Việt',
					       position=0,required=0 WHERE id=? AND group_id=?
					""", source.senses, source.attribute, source.oldGroup);
			if (changed != 1 || db.update("DELETE FROM schema_attribute_groups WHERE id=?", source.oldGroup) != 1) {
				throw new IllegalStateException("Cannot merge translation group for schema " + source.schema);
			}
			db.update("UPDATE schema_attribute_groups SET label='Nghĩa và ví dụ' WHERE id=? AND label IN ('Ví dụ câu','Ví dụ & Ngữ cảnh')", source.senses);
			db.update("UPDATE templates SET version=version+1,updated_at=NOW(6) WHERE schema_id=?", source.schema);
			log.info("Merged {} translation rows into examples for schema {}", moved, source.schema);
		}
	}

	private static long count(JdbcTemplate db, long group) {
		return db.queryForObject("SELECT COUNT(*) FROM topic_item_attribute_groups WHERE group_definition_id=?",
				Long.class, group);
	}

	private static void mergeLayout(JdbcTemplate db, Source source, long template) {
		List<Element> elements = new ArrayList<>(db.query("""
				SELECT e.id,e.type,e.side,e.section_label,f.schema_attribute_id,a.group_id
				FROM template_elements e LEFT JOIN template_fields f ON f.element_id=e.id
				LEFT JOIN schema_attributes a ON a.id=f.schema_attribute_id
				WHERE e.template_id=? ORDER BY e.position FOR UPDATE
				""", (rs, n) -> new Element(rs.getLong(1), rs.getString(2), rs.getString(3),
				rs.getString(4), rs.getObject(5, Long.class), rs.getObject(6, Long.class)), template));
		for (int i = 1; i < elements.size(); i++) {
			Element field = elements.get(i);
			Element header = elements.get(i - 1);
			if (!Long.valueOf(source.attribute).equals(field.attribute) || !"SECTION_BREAK".equals(header.type)
					|| !"Nghĩa tiếng Việt".equals(header.label)) continue;
			if (i + 1 < elements.size() && !"SECTION_BREAK".equals(elements.get(i + 1).type)) continue;
			Element target = elements.stream().filter(e -> Long.valueOf(source.senses).equals(e.group)
					&& e.side.equals(field.side)).findFirst().orElse(null);
			db.update("UPDATE template_fields SET hide_if_empty=1,field_label='Nghĩa tiếng Việt' WHERE element_id=?", field.id);
			if (target == null) {
				// Reverse cards must keep the meaning on the question side.
				db.update("UPDATE template_elements SET section_label=NULL WHERE id=?", header.id);
				return;
			}
			elements.remove(field);
			elements.remove(header);
			elements.add(elements.indexOf(target), field);
			db.update("DELETE FROM template_elements WHERE id=?", header.id);
			// Free the unique (template_id, position) slots before assigning the final ordering.
			db.update("UPDATE template_elements SET position=-position-1 WHERE template_id=?", template);
			for (int k = 0; k < elements.size(); k++) {
				db.update("UPDATE template_elements SET position=? WHERE id=?", k, elements.get(k).id);
			}
			return;
		}
	}
}
