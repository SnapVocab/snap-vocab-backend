package vn.ptit.snapvocab.scan.domain.dto.scan;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import vn.ptit.snapvocab.dictionary.domain.dto.LookupResultDTO;

/**
 * Một vật thể nhận diện được cùng mục từ khớp nếu có. Trường word rỗng khi tra từ điển không thấy.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScanItemDTO {

	private String label;
	private double score;
	private String source;
	/** Mức độ tin cậy hiển thị trên app, gồm HIGH, MEDIUM và LOW. */
	private String reliability;
	private BoundingBoxDTO box;
	private LookupResultDTO word;
}

