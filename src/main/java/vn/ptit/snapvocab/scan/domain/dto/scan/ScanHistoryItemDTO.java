package vn.ptit.snapvocab.scan.domain.dto.scan;

import java.time.Instant;
import java.util.List;
import vn.ptit.snapvocab.scan.domain.enumeration.ScanErrorCode;
import vn.ptit.snapvocab.scan.domain.enumeration.ScanStatus;

/**
 * Một dòng lịch sử scan, mở lại được theo requestId kể cả khi user rời màn hình chờ trước lúc xử lý xong.
 * @param words tối đa bốn từ khác nhau để hiển thị nhanh.
 * @param imageUrl URL đọc ảnh có thời hạn, có giá trị khi job DONE.
 */
public record ScanHistoryItemDTO(
		String requestId,
		ScanStatus status,
		ScanErrorCode errorCode,
		Instant createdAt,
		Instant finishedAt,
		Integer detectionCount,
		List<String> words,
		String imageUrl
) {
}
