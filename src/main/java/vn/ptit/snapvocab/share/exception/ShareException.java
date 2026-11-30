package vn.ptit.snapvocab.share.exception;

/** The app receives {@code code} as the error and {@code details} (if any) as the response data. */
public class ShareException extends RuntimeException {

	private final ShareErrorCode code;
	private final transient Object details;

	public ShareException(ShareErrorCode code, String message) {
		this(code, message, null);
	}

	public ShareException(ShareErrorCode code, String message, Object details) {
		super(message);
		this.code = code;
		this.details = details;
	}

	public ShareErrorCode getCode() {
		return code;
	}

	public Object getDetails() {
		return details;
	}
}
