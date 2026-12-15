package vn.ptit.snapvocab.notification.domain.enumeration;

import org.springframework.http.HttpStatus;

/** Lỗi Bean Validation dùng thông báo chung của backend. */
public enum NotificationErrorCode {
	INVALID_DEVICE_TOKEN(HttpStatus.BAD_REQUEST),
	ROUTE_NOT_ALLOWED(HttpStatus.BAD_REQUEST),
	/** Dùng cùng mã khi ID không tồn tại và khi thông báo thuộc người khác. */
	NOTIFICATION_NOT_FOUND(HttpStatus.NOT_FOUND),
	DUPLICATE_NOTIFICATION(HttpStatus.CONFLICT),
	NOTIFICATION_ALREADY_REVOKED(HttpStatus.BAD_REQUEST),
	CANNOT_REVOKE_NOTIFICATION_TYPE(HttpStatus.BAD_REQUEST),
	INVALID_RECALL_REASON(HttpStatus.BAD_REQUEST);

	private final HttpStatus status;

	NotificationErrorCode(HttpStatus status) {
		this.status = status;
	}

	public HttpStatus getStatus() {
		return status;
	}
}
