package vn.ptit.snapvocab.scan.domain.dto.scan;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Kết quả nhận diện gồm danh sách vật thể và kích thước ảnh dùng để vẽ khung.
 * Luồng multipart cũ có thể kèm ảnh đã vẽ sẵn. Các khung dùng cùng hệ tọa độ với kích thước được trả.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScanResultDTO {

	private String annotatedImageBase64;
	private String annotatedImageMime;
	private int imageWidth;
	private int imageHeight;
	private List<ScanItemDTO> items;
}

