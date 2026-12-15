package vn.ptit.snapvocab.share.exception;

import org.springframework.http.HttpStatus;

public enum ShareErrorCode {
	/** Chỉ chủ bộ từ cá nhân được cấp mã. Bộ hệ thống đã có luồng truy cập công khai. */
	COLLECTION_NOT_SHAREABLE(HttpStatus.FORBIDDEN),
	/** Mã nhập sai hoặc chủ bộ đã tắt chia sẻ. */
	SHARE_NOT_FOUND(HttpStatus.NOT_FOUND),
	/** Văn bản không có đoạn phù hợp định dạng mã chia sẻ. */
	SHARE_CODE_INVALID(HttpStatus.BAD_REQUEST),
	/** Người nhập là chủ bộ từ. */
	SHARE_OWN_COLLECTION(HttpStatus.BAD_REQUEST),
	/** User còn giữ một bản sao. Details kèm ID bản sao đang có. */
	SHARE_ALREADY_IMPORTED(HttpStatus.CONFLICT),
	/** Số thẻ vượt giới hạn sao chép mỗi lần. Details mang giới hạn. */
	SHARE_TOO_LARGE(HttpStatus.UNPROCESSABLE_ENTITY),
	/** Đã thử quá nhiều mã lạ trong giờ, cần chờ đến khi giới hạn mở lại. */
	SHARE_TOO_MANY_ATTEMPTS(HttpStatus.TOO_MANY_REQUESTS);

	private final HttpStatus status;

	ShareErrorCode(HttpStatus status) {
		this.status = status;
	}

	public HttpStatus getStatus() {
		return status;
	}
}
