package vn.ptit.snapvocab.mnemonic.exception;

/** App nhận code ở trường lỗi và details ở dữ liệu phản hồi nếu có. */
public class MnemonicException extends RuntimeException {

	private final MnemonicErrorCode code;
	private final transient Object details;

	public MnemonicException(MnemonicErrorCode code, String message) {
		this(code, message, null, null);
	}

	public MnemonicException(MnemonicErrorCode code, String message, Object details, Throwable cause) {
		super(message, cause);
		this.code = code;
		this.details = details;
	}

	public MnemonicErrorCode getCode() {
		return code;
	}

	public Object getDetails() {
		return details;
	}
}
