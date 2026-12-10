package vn.ptit.snapvocab.badge.domain.enumeration;

import org.springframework.http.HttpStatus;

/** Các mã lỗi khi admin chỉnh huy hiệu. ID không có dùng lỗi tài nguyên BADGE_NOT_FOUND. */
public enum BadgeErrorCode {
	VALIDATION_ERROR(HttpStatus.BAD_REQUEST),
	/** Vật phẩm thưởng phải là khung đã công bố và không bán. */
	REWARD_ITEM_NOT_ELIGIBLE(HttpStatus.BAD_REQUEST),
	FIELD_LOCKED(HttpStatus.CONFLICT),
	VERSION_CONFLICT(HttpStatus.CONFLICT);

	private final HttpStatus status;

	BadgeErrorCode(HttpStatus status) {
		this.status = status;
	}

	public HttpStatus getStatus() {
		return status;
	}
}
