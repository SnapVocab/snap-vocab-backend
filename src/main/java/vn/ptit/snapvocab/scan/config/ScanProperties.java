package vn.ptit.snapvocab.scan.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "scan")
@Data
public class ScanProperties {

	/** Số lượt scan tối đa mỗi user mỗi ngày. Job FAILED được loại khỏi phép đếm. */
	private int quotaPerDay = 20;

	/** Quota dùng mốc nửa đêm theo múi giờ này. */
	private String zone = "Asia/Ho_Chi_Minh";

	/**
	 * Số worker backend gọi AI cùng lúc. Có thể để một worker nếu AI chỉ xử lý một ảnh mỗi lần trên GPU.
	 */
	private int workers = 1;

	/**
	 * Số job chờ tối đa sau các worker đang chạy. Queue đầy trả AI_QUEUE_FULL.
	 */
	private int queueCapacity = 3;

	/** Khoảng đệm trước khi sweeper kết luận job đã quá hạn. */
	private int staleMarginSeconds = 30;

	/** Ngưỡng nhãn thấp nhất để hiện trên app. LOW giữ mọi mức độ tin cậy. */
	private String minReliability = "LOW";

	/** Bật một lần khi khởi động để bổ sung dữ liệu thống kê scan cũ, rồi tắt lại. */
	private boolean detectionsBackfill = false;
}

