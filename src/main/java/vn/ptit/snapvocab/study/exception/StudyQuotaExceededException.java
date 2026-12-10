package vn.ptit.snapvocab.study.exception;

/** User đã hết hạn mức thẻ mới hoặc thẻ ôn của bộ từ trong ngày. */
public class StudyQuotaExceededException extends RuntimeException {
	public StudyQuotaExceededException() {
		super("DAILY_QUOTA_REACHED");
	}
}
