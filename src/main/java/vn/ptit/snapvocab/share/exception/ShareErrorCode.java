package vn.ptit.snapvocab.share.exception;

import org.springframework.http.HttpStatus;

public enum ShareErrorCode {
	/** Only the owner of a learner collection can share it; system collections are already open to everyone. */
	COLLECTION_NOT_SHAREABLE(HttpStatus.FORBIDDEN),
	/** No active share has this code: mistyped, or the owner turned sharing off. */
	SHARE_NOT_FOUND(HttpStatus.NOT_FOUND),
	/** The text holds nothing shaped like a share code. */
	SHARE_CODE_INVALID(HttpStatus.BAD_REQUEST),
	/** The learner's own collection. */
	SHARE_OWN_COLLECTION(HttpStatus.BAD_REQUEST),
	/** The learner still has a copy of this collection; details carry its id. */
	SHARE_ALREADY_IMPORTED(HttpStatus.CONFLICT),
	/** Too many cards to copy at once; details carry the limit. */
	SHARE_TOO_LARGE(HttpStatus.UNPROCESSABLE_ENTITY),
	/** Too many unknown codes tried this hour, to keep codes from being guessed. */
	SHARE_TOO_MANY_ATTEMPTS(HttpStatus.TOO_MANY_REQUESTS);

	private final HttpStatus status;

	ShareErrorCode(HttpStatus status) {
		this.status = status;
	}

	public HttpStatus getStatus() {
		return status;
	}
}
