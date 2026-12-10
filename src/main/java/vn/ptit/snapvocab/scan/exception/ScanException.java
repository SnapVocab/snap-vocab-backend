package vn.ptit.snapvocab.scan.exception;

import vn.ptit.snapvocab.common.dto.RestResponse;

import vn.ptit.snapvocab.scan.domain.enumeration.ScanErrorCode;

/**
 * Lỗi scan có mã máy đọc được. App nhận code và details nếu có, ví dụ thông tin quota.
 * Message diễn giải lỗi cho log vận hành.
 */
public class ScanException extends RuntimeException {

	private final ScanErrorCode code;
	private final transient Object details;

	public ScanException(ScanErrorCode code, String message) {
		this(code, message, null, null);
	}

	public ScanException(ScanErrorCode code, String message, Throwable cause) {
		this(code, message, null, cause);
	}

	public ScanException(ScanErrorCode code, String message, Object details, Throwable cause) {
		super(message, cause);
		this.code = code;
		this.details = details;
	}

	public ScanErrorCode getCode() {
		return code;
	}

	public Object getDetails() {
		return details;
	}
}

