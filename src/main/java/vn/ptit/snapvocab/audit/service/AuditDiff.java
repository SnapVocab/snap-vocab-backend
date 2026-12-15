package vn.ptit.snapvocab.audit.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import java.util.ArrayList;
import java.util.List;
import vn.ptit.snapvocab.audit.domain.dto.AuditChange;

/** Tính các trường đổi trong bản ghi audit. Dùng ObjectMapper của Spring để Instant được ghi đúng định dạng. */
public final class AuditDiff {

	private AuditDiff() {
	}

	/**
	 * So giá trị JSON theo thứ tự danh sách trường. before rỗng là tạo mới, after rỗng là xóa, giữ giá trị của phía có dữ liệu.
	 */
	public static List<AuditChange> of(ObjectMapper om, Object before, Object after, List<String> fields) {
		JsonNode b = before == null ? null : om.valueToTree(before);
		JsonNode a = after == null ? null : om.valueToTree(after);
		List<AuditChange> out = new ArrayList<>();
		for (String field : fields) {
			JsonNode bv = value(b, field);
			JsonNode av = value(a, field);
			if (!bv.equals(av)) {
				out.add(new AuditChange(field, bv, av));
			}
		}
		return out;
	}

	/** Dựng thay đổi một trường cho hành động không có form, ví dụ trạng thái DRAFT sang PUBLISHED. */
	public static AuditChange change(ObjectMapper om, String field, Object before, Object after) {
		return new AuditChange(field, node(om, before), node(om, after));
	}

	public static boolean touches(List<AuditChange> changes, String... fields) {
		return changes.stream().anyMatch(c -> List.of(fields).contains(c.field()));
	}

	private static JsonNode value(JsonNode node, String field) {
		JsonNode v = node == null ? null : node.get(field);
		return v == null ? NullNode.instance : v;
	}

	private static JsonNode node(ObjectMapper om, Object value) {
		return value == null ? NullNode.instance : om.valueToTree(value);
	}
}
