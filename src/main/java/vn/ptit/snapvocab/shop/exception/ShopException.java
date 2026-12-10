package vn.ptit.snapvocab.shop.exception;

import vn.ptit.snapvocab.shop.domain.enumeration.ShopErrorCode;

/**
 * Lỗi nghiệp vụ của cửa hàng. Mã lỗi cho app biết cách phản hồi và details mang dữ liệu bổ sung nếu có.
 * Ví dụ khi giá thay đổi, details có thể chứa {@code currentPrice} để app hiển thị lại giá.
 */
public class ShopException extends RuntimeException {

	private final ShopErrorCode code;
	private final transient Object details;

	/** Tạo lỗi chỉ cần mã nghiệp vụ và thông báo. */
	public ShopException(ShopErrorCode code, String message) {
		this(code, message, null);
	}

	/** Tạo lỗi kèm dữ liệu cần trả cho client để xử lý tình huống cụ thể. */
	public ShopException(ShopErrorCode code, String message, Object details) {
		super(message);
		this.code = code;
		this.details = details;
	}

	/** Trả mã nghiệp vụ dùng khi dựng HTTP response. */
	public ShopErrorCode getCode() {
		return code;
	}

	/** Trả dữ liệu bổ sung hoặc null nếu mã lỗi đã đủ để client xử lý. */
	public Object getDetails() {
		return details;
	}
}
