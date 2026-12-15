package vn.ptit.snapvocab.scan.domain.dto.scan;

/**
 * Một vùng nhận diện từ AI với nhãn, thứ tự ưu tiên và độ tin cậy.
 * @param headword từ chính dùng để tra khi từ điển không có cả nhãn.
 * @param score điểm dùng để xếp hạng theo nguồn nhận diện.
 * @param reliability mức HIGH, MEDIUM hoặc LOW dựa trên nguồn.
 */
public record DetectionDTO(
		String label,
		String headword,
		double score,
		String source,
		String reliability,
		BoundingBoxDTO box
) {
}

