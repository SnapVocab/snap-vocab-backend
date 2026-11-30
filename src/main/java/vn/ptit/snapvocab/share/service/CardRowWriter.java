package vn.ptit.snapvocab.share.service;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Component;

/**
 * Writes copied cards with JDBC batches: one round trip per kind of row instead of one per row. Through JPA every
 * card, group and value was its own INSERT (identity ids rule out Hibernate batching), and against a remote database
 * a 38-card collection took about 30 seconds. Joins the caller's transaction.
 */
@Component
public class CardRowWriter {

	/** One field group of a copied card. */
	public record GroupRow(long itemId, long definitionId, short position) {
	}

	/** One field value of a copied card. */
	public record ValueRow(long groupId, long attributeId, String value) {
	}

	private final JdbcTemplate jdbc;

	public CardRowWriter(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/** New card ids, in the order of {@code topicIds}. */
	public List<Long> insertItems(List<Long> topicIds, Instant now) {
		Timestamp at = Timestamp.from(now);
		return insertReturningIds("INSERT INTO topic_items (topic_id, created_at) VALUES (?, ?)", topicIds.size(),
				(ps, i) -> {
					ps.setLong(1, topicIds.get(i));
					ps.setTimestamp(2, at);
				});
	}

	/** New group ids, in the order of {@code rows}. */
	public List<Long> insertGroups(List<GroupRow> rows) {
		return insertReturningIds(
				"INSERT INTO topic_item_attribute_groups (topic_item_id, group_definition_id, position) VALUES (?, ?, ?)",
				rows.size(), (ps, i) -> {
					GroupRow row = rows.get(i);
					ps.setLong(1, row.itemId());
					ps.setLong(2, row.definitionId());
					ps.setShort(3, row.position());
				});
	}

	public void insertValues(List<ValueRow> rows, Instant now) {
		if (rows.isEmpty()) {
			return;
		}
		Timestamp at = Timestamp.from(now);
		jdbc.batchUpdate("INSERT INTO topic_item_attribute_values "
				+ "(group_instance_id, schema_attribute_id, value, created_at, updated_at) VALUES (?, ?, ?, ?, ?)",
				new BatchPreparedStatementSetter() {
					@Override
					public void setValues(PreparedStatement ps, int i) throws SQLException {
						ValueRow row = rows.get(i);
						ps.setLong(1, row.groupId());
						ps.setLong(2, row.attributeId());
						ps.setString(3, row.value());
						ps.setTimestamp(4, at);
						ps.setTimestamp(5, at);
					}

					@Override
					public int getBatchSize() {
						return rows.size();
					}
				});
	}

	private interface RowSetter {
		void set(PreparedStatement ps, int index) throws SQLException;
	}

	private List<Long> insertReturningIds(String sql, int count, RowSetter setter) {
		if (count == 0) {
			return List.of();
		}
		GeneratedKeyHolder keys = new GeneratedKeyHolder();
		jdbc.batchUpdate(con -> con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS),
				new BatchPreparedStatementSetter() {
					@Override
					public void setValues(PreparedStatement ps, int i) throws SQLException {
						setter.set(ps, i);
					}

					@Override
					public int getBatchSize() {
						return count;
					}
				}, keys);
		List<Long> ids = new ArrayList<>(count);
		for (Map<String, Object> key : keys.getKeyList()) {
			ids.add(((Number) key.values().iterator().next()).longValue());
		}
		if (ids.size() != count) {
			throw new IllegalStateException("Expected " + count + " generated ids, got " + ids.size());
		}
		return ids;
	}
}
