package vn.ptit.snapvocab.audit.domain.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import vn.ptit.snapvocab.audit.domain.enumeration.AuditArea;
import vn.ptit.snapvocab.audit.domain.enumeration.AuditKind;
import vn.ptit.snapvocab.common.dto.Meta;

/** Trang nhật ký audit kèm dữ liệu tổng hợp của khoảng đang xem. */
public record AuditLogResponseDTO(List<AuditEntryDTO> data, Meta meta, Summary summary) {

	/** Phần tổng hợp dùng khoảng ngày và đối tượng nếu có, trước các bộ lọc chi tiết. */
	public record Summary(long total, Map<AuditKind, Long> byKind, List<Day> daily, List<Area> areas,
			List<ActorCount> actors) {
	}

	public record Day(LocalDate day, long count) {
	}

	public record Area(AuditArea area, long count) {
	}

	/** {@code actor} rỗng khi thao tác do hệ thống thực hiện. */
	public record ActorCount(AuditEntryDTO.Actor actor, long count) {
	}
}
