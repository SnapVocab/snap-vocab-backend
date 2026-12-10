package vn.ptit.snapvocab.scan.domain.enumeration;

import vn.ptit.snapvocab.common.dto.RestResponse;

import org.springframework.http.HttpStatus;

/**
 * Mã lỗi scan dùng ở trường error của response lỗi và errorCode khi app đọc job.
 * Tên enum là một phần của hợp đồng với app.
 */
public enum ScanErrorCode {

	/** Ảnh không hợp lệ, sai định dạng, vượt dung lượng, không giải mã được hoặc key không thuộc người gọi. */
	INVALID_IMAGE(HttpStatus.BAD_REQUEST),
	/** User đã hết quota ngày. Response kèm số lượt và mốc reset. */
	QUOTA_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS),
	/** Hàng đợi đầy. Yêu cầu lỗi này không chiếm quota. */
	AI_QUEUE_FULL(HttpStatus.SERVICE_UNAVAILABLE),
	/** Chưa truy cập được AI hoặc model chưa sẵn sàng. */
	AI_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE),
	/** Hết thời gian chờ phản hồi theo ai-service.read-timeout-ms. */
	AI_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT),
	/** AI xử lý lỗi hoặc trả phản hồi không thể dùng. */
	AI_ERROR(HttpStatus.BAD_GATEWAY),
	/** Job bị mất khi khởi động lại hoặc đã qua giới hạn thời gian xử lý. */
	INTERRUPTED(HttpStatus.INTERNAL_SERVER_ERROR);

	private final HttpStatus status;

	ScanErrorCode(HttpStatus status) {
		this.status = status;
	}

	public HttpStatus getStatus() {
		return status;
	}
}

