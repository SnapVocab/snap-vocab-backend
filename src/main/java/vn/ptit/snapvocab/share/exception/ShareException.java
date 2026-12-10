package vn.ptit.snapvocab.share.exception;

/** Phản hồi lỗi mang code và dữ liệu details của tình huống nếu có. */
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
