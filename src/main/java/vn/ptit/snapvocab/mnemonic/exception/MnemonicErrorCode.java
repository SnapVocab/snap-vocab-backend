package vn.ptit.snapvocab.mnemonic.exception;

import org.springframework.http.HttpStatus;

public enum MnemonicErrorCode {
	/** Người học chưa có bản ghi ôn của từ này. */
	ITEM_NOT_FOUND(HttpStatus.NOT_FOUND),
	/** Số lần quên chưa đạt ngưỡng MIN_FORGET_COUNT. */
	NOT_A_LEECH(HttpStatus.BAD_REQUEST),
	/** Thẻ thiếu từ chính để tạo mẹo. */
	WORD_MISSING(HttpStatus.BAD_REQUEST),
	/** Đã dùng hết lượt tạo trong ngày. Details mang giới hạn. */
	MNEMONIC_QUOTA_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS),
	/** Các provider thất bại hoặc không trả nội dung dùng được. Lượt tạo được hoàn lại. */
	AI_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE);

	private final HttpStatus status;

	MnemonicErrorCode(HttpStatus status) {
		this.status = status;
	}

	public HttpStatus getStatus() {
		return status;
	}
}
