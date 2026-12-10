package vn.ptit.snapvocab.vocab.exception;

/**
 * Không lấy được khóa cần để xóa bộ từ hệ thống. Lượt học, tạo quiz hoặc sửa nội dung có thể đang giữ khóa.
 * Dừng yêu cầu xóa để tránh chờ vòng với luồng ôn. Admin có thể thử lại sau.
 */
public class CollectionBusyException extends RuntimeException {

	public static final String CODE = "COLLECTION_BUSY";

	public CollectionBusyException() {
		super("The collection is being used right now; nothing was deleted");
	}
}
