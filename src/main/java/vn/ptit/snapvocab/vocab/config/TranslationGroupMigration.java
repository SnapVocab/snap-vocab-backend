package vn.ptit.snapvocab.vocab.config;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Runs in the initializer transaction. The old attribute ID remains bound to every card and template. */
@Slf4j
public final class TranslationGroupMigration {
	private TranslationGroupMigration() {}

	private record Source(long schema, long attribute) {}
	private record Layout(long template, int position, String side, boolean startsSection, boolean endsSection) {}

	public static void migrate(JdbcTemplate db) {
		if (!TransactionSynchronizationManager.isActualTransactionActive()) {
			throw new IllegalStateException("Translation migration needs a transaction");
		}
		List<Source> sources = db.query("""
				SELECT s.id, a.id FROM `schemas` s
				JOIN schema_attribute_groups g ON g.schema_id=s.id AND g.name='main' AND g.multiple=0
				JOIN schema_attributes a ON a.group_id=g.id AND a.name='translation' AND a.data_type='TEXT'
				WHERE (s.code='DEFAULT_ENGLISH' OR (s.is_system=0 AND (s.code IS NULL OR s.code LIKE 'CUSTOM%')))
				  AND NOT EXISTS (SELECT 1 FROM schema_attribute_groups x WHERE x.schema_id=s.id AND x.name='translations')
				ORDER BY s.id FOR UPDATE
				""", (rs, n) -> new Source(rs.getLong(1), rs.getLong(2)));
		for (Source source : sources) {
			var layouts = db.query("""
					SELECT t.id,e.position,e.side,p.type='SECTION_BREAK',
					       (n.id IS NULL OR n.side<>e.side OR n.type='SECTION_BREAK')
					FROM templates t JOIN template_elements e ON e.template_id=t.id
					JOIN template_fields f ON f.element_id=e.id
					JOIN template_elements p ON p.template_id=t.id AND p.position=e.position-1 AND p.side=e.side
					LEFT JOIN template_elements n ON n.template_id=t.id AND n.position=e.position+1
					WHERE t.schema_id=? AND f.schema_attribute_id=? AND f.semantic_role='NATIVE_TRANSLATION'
					  AND f.hidden=0 AND p.type IN ('SECTION_BREAK','FIELD')
					  AND NOT EXISTS (SELECT 1 FROM template_elements b WHERE b.template_id=t.id
					      AND b.position<e.position AND b.type='SECTION_BREAK' AND b.repeatable=1
					      AND NOT EXISTS (SELECT 1 FROM template_elements c WHERE c.template_id=t.id
					      AND c.type='SECTION_BREAK' AND c.position BETWEEN b.position+1 AND e.position-1))
					""", (rs, n) -> new Layout(rs.getLong(1),rs.getInt(2),rs.getString(3),rs.getBoolean(4),rs.getBoolean(5)),
					source.schema(), source.attribute());
			int templates = db.queryForObject("SELECT count(*) FROM templates WHERE schema_id=?", Integer.class, source.schema());
			int uses = db.queryForObject("SELECT count(*) FROM template_fields WHERE schema_attribute_id=?", Integer.class, source.attribute());
			if (templates == 0 || layouts.size() != uses || layouts.stream().map(Layout::template).distinct().count() != templates
					|| layouts.size() != templates) {
				log.warn("Leaving customized translation layout unchanged for schema {}", source.schema());
				continue;
			}
			db.update("""
					INSERT INTO schema_attribute_groups(schema_id,name,label,multiple,position,created_at,updated_at)
					VALUES (?,'translations','Nghĩa tiếng Việt',1,1,NOW(6),NOW(6))
					""", source.schema());
			long group = db.queryForObject("SELECT id FROM schema_attribute_groups WHERE schema_id=? AND name='translations'",
					Long.class, source.schema());
			db.update("UPDATE schema_attribute_groups SET position=position+1 WHERE schema_id=? AND position>=1 AND id<>?", source.schema(), group);
			db.update("UPDATE schema_attributes SET group_id=?,position=0,required=0 WHERE id=?", group, source.attribute());
			int inserted = db.update("""
					INSERT INTO topic_item_attribute_groups(topic_item_id,group_definition_id,position)
					SELECT gi.topic_item_id,?,1 FROM topic_item_attribute_values v
					JOIN topic_item_attribute_groups gi ON gi.id=v.group_instance_id
					WHERE v.schema_attribute_id=?
					""", group, source.attribute());
			int moved = db.update("""
					UPDATE topic_item_attribute_values v JOIN topic_item_attribute_groups oldg ON oldg.id=v.group_instance_id
					JOIN topic_item_attribute_groups newg ON newg.topic_item_id=oldg.topic_item_id AND newg.group_definition_id=?
					SET v.group_instance_id=newg.id WHERE v.schema_attribute_id=?
					""", group, source.attribute());
			if (inserted != moved) throw new IllegalStateException("Translation count changed during migration");
			for (Layout layout : layouts) splitSection(db, layout);
			int split = splitDictionaryValues(db, source, group);
			log.info("Migrated schema {}: {} translations moved, {} verified lists split", source.schema(), moved, split);
		}
	}

	private static void splitSection(JdbcTemplate db, Layout layout) {
		int pos = layout.position();
		int before = layout.startsSection() ? 0 : 1;
		int after = layout.endsSection() ? 0 : 1;
		if (before + after > 0) {
			db.update("UPDATE template_elements SET position=position+? WHERE template_id=? AND position>? ORDER BY position DESC",
					before + after, layout.template(), pos);
		}
		if (before > 0) {
			db.update("UPDATE template_elements SET position=position+1 WHERE template_id=? AND position=?", layout.template(), pos);
			section(db, layout, pos, true, "Nghĩa tiếng Việt");
		} else {
			db.update("UPDATE template_elements SET repeatable=1,section_label='Nghĩa tiếng Việt' WHERE template_id=? AND position=?",
					layout.template(), pos - 1);
		}
		if (after > 0) section(db, layout, pos + before + 1, false, null);
		db.update("UPDATE templates SET version=version+1,updated_at=NOW(6) WHERE id=?", layout.template());
	}

	private static void section(JdbcTemplate db, Layout layout, int position, boolean repeat, String label) {
		db.update("""
				INSERT INTO template_elements(template_id,position,side,type,repeatable,section_label)
				VALUES (?,?,?,'SECTION_BREAK',?,?)
				""", layout.template(), position, layout.side(), repeat, label);
	}

	// Never split arbitrary punctuation in learner notes. The complete list must match one dictionary entry.
	private static int splitDictionaryValues(JdbcTemplate db, Source source, long group) {
		record Candidate(long id, long item, String text, long word) {}
		Map<Candidate, Set<String>> entries = new HashMap<>();
		db.query("""
				SELECT v.id,gi.topic_item_id,v.value,w.id,COALESCE(tr.translation,d.definition)
				FROM topic_item_attribute_values v JOIN topic_item_attribute_groups gi ON gi.id=v.group_instance_id
				JOIN topic_item_attribute_groups mg ON mg.topic_item_id=gi.topic_item_id
				JOIN schema_attribute_groups g ON g.id=mg.group_definition_id AND g.schema_id=? AND g.name='main'
				JOIN schema_attributes a ON a.group_id=g.id AND a.name='word'
				JOIN topic_item_attribute_values term ON term.group_instance_id=mg.id AND term.schema_attribute_id=a.id
				JOIN words w ON w.word=term.value AND w.lang_code='en' AND w.deleted_at IS NULL
				LEFT JOIN translations tr ON tr.word_id=w.id AND tr.lang_code='vi' AND TRIM(tr.translation)<>''
				LEFT JOIN word_definitions wd ON wd.word_id=w.id AND tr.id IS NULL
				LEFT JOIN definitions d ON d.id=wd.definition_id AND d.definition_lang='vi'
				WHERE v.schema_attribute_id=? AND v.value LIKE '%; %' AND (tr.id IS NOT NULL OR d.id IS NOT NULL)
				""", rs -> {
			String value = rs.getString(5).trim();
			if (!value.isEmpty()) entries.computeIfAbsent(new Candidate(rs.getLong(1), rs.getLong(2),
					rs.getString(3), rs.getLong(4)), ignored -> new LinkedHashSet<>()).add(value);
		}, source.schema(), source.attribute());
		Set<Long> changed = new LinkedHashSet<>();
		for (var entry : entries.entrySet()) {
			var candidate = entry.getKey();
			var parts = Arrays.asList(candidate.text().split("; ", -1));
			if (parts.size() != entry.getValue().size() || !entry.getValue().equals(new LinkedHashSet<>(parts))
					|| !changed.add(candidate.id())) continue;
			db.update("UPDATE topic_item_attribute_values SET value=? WHERE id=?", parts.get(0), candidate.id());
			for (int i = 1; i < parts.size(); i++) {
				db.update("INSERT INTO topic_item_attribute_groups(topic_item_id,group_definition_id,position) VALUES (?,?,?)",
						candidate.item(), group, i + 1);
				db.update("""
						INSERT INTO topic_item_attribute_values(group_instance_id,schema_attribute_id,value,created_at,updated_at)
						VALUES (LAST_INSERT_ID(),?,?,NOW(6),NOW(6))
						""", source.attribute(), parts.get(i));
			}
		}
		return changed.size();
	}
}
