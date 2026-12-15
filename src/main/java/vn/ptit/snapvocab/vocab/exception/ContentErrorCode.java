package vn.ptit.snapvocab.vocab.exception;

import org.springframework.http.HttpStatus;

/** Các mã lỗi của API nội dung quản trị. Tên enum là giá trị app nhận được. */
public enum ContentErrorCode {
	/** Đối tượng đã được sửa kể từ lúc mở form. details.currentVersion là phiên bản hiện tại nếu biết. */
	VERSION_CONFLICT(HttpStatus.CONFLICT),
	/** Khôi phục mục từ đã xóa mềm trước khi chỉnh sửa. */
	WORD_DELETED(HttpStatus.CONFLICT),
	WORD_ALREADY_EXISTS(HttpStatus.CONFLICT),
	WORD_NOT_DELETED(HttpStatus.CONFLICT),
	/** Topic đang có lịch ôn, hoạt động ngày, quiz hoặc truyện nên yêu cầu xóa bị chặn. */
	TOPIC_HAS_LEARNING_DATA(HttpStatus.CONFLICT),
	TOPIC_ALREADY_HIDDEN(HttpStatus.CONFLICT),
	TOPIC_NOT_HIDDEN(HttpStatus.CONFLICT),
	/** Khôi phục topic cha để lấy lại các topic con đã bị ẩn cùng nó. */
	TOPIC_PARENT_HIDDEN(HttpStatus.CONFLICT),
	/** Topic còn topic con. details.children cho biết số topic con. */
	TOPIC_HAS_CHILDREN(HttpStatus.CONFLICT),
	/** Thẻ hệ thống đã được học nên lịch sử cần được giữ. */
	TOPIC_ITEM_HAS_LEARNING_DATA(HttpStatus.CONFLICT),
	/** Template thiếu hoặc có nhiều trường cho một role Quiz cần. Details ghi chế độ, role và loại lỗi. */
	TEMPLATE_BINDING_INVALID(HttpStatus.UNPROCESSABLE_ENTITY),
	/** Body không đạt quy tắc nghiệp vụ. details.field chỉ đường dẫn của trường lỗi. */
	VALIDATION_ERROR(HttpStatus.BAD_REQUEST);

	private final HttpStatus status;

	ContentErrorCode(HttpStatus status) {
		this.status = status;
	}

	public HttpStatus getStatus() {
		return status;
	}
}
