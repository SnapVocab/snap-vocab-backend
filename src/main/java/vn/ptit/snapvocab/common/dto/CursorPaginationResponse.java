package vn.ptit.snapvocab.common.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class CursorPaginationResponse<T> {

	private T data;
	private Long nextCursor; // ID dùng làm mốc đọc trang tiếp theo. Null khi đã hết.
	private Boolean hasNext; // Cho biết còn dữ liệu sau trang hiện tại hay không.

	/** Tổng số mục chỉ gửi ở trang đầu để app hiện số lượng trong tiêu đề. */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	private Long total;

}
