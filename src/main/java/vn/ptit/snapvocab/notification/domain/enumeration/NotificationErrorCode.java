package vn.ptit.snapvocab.notification.domain.enumeration;

import org.springframework.http.HttpStatus;

/** notification.md §4.2. Bean-validation failures stay the shared {@code Validation failed}. */
public enum NotificationErrorCode {
	INVALID_DEVICE_TOKEN(HttpStatus.BAD_REQUEST),
	ROUTE_NOT_ALLOWED(HttpStatus.BAD_REQUEST),
	/** Unknown id or someone else's: never tell which. */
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
