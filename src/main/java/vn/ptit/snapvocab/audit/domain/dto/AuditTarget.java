package vn.ptit.snapvocab.audit.domain.dto;

import java.util.List;
import vn.ptit.snapvocab.audit.domain.enumeration.AuditTargetType;

/** Đối tượng bị thay đổi do service nghiệp vụ xác định. Chỉ topic dùng danh sách cha. */
public record AuditTarget(AuditTargetType type, String id, String name, String code, List<Long> parents) {

	public static AuditTarget of(AuditTargetType type, Object id, String name, String code) {
		return new AuditTarget(type, String.valueOf(id), name, code, null);
	}
}
