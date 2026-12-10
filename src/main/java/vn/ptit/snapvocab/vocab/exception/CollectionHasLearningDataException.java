package vn.ptit.snapvocab.vocab.exception;

/**
 * Bộ từ hệ thống còn lịch ôn, lượt học, cài đặt hoặc dữ liệu quiz nên không được xóa hẳn.
 * learners có thể bằng 0 khi dòng cần bảo vệ thiếu chủ sở hữu. Điều kiện chặn xóa vẫn áp dụng.
 */
public class CollectionHasLearningDataException extends RuntimeException {

	public static final String CODE = "COLLECTION_HAS_LEARNING_DATA";

	private final long learners;

	public CollectionHasLearningDataException(long learners) {
		super(learners + " learners have study data in this collection");
		this.learners = learners;
	}

	public long getLearners() {
		return learners;
	}
}
