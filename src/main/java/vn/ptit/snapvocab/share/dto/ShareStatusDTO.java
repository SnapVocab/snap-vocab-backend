package vn.ptit.snapvocab.share.dto;

import java.time.Instant;

/**
 * Trạng thái chia sẻ khi chủ bộ từ xem. code có dạng SV-K7QM-4XPA và rỗng nếu đang tắt.
 * importCount chỉ đếm lượt nhập của mã hiện tại.
 */
public record ShareStatusDTO(boolean active, String code, boolean includeImages, int importCount, Instant createdAt) {

	public static ShareStatusDTO off() {
		return new ShareStatusDTO(false, null, false, 0, null);
	}
}
