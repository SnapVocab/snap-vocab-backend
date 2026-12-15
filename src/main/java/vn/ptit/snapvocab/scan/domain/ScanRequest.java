package vn.ptit.snapvocab.scan.domain;

import vn.ptit.snapvocab.user.domain.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import vn.ptit.snapvocab.common.domain.BaseTimeEntity;
import vn.ptit.snapvocab.scan.domain.enumeration.ScanErrorCode;
import vn.ptit.snapvocab.scan.domain.enumeration.ScanStatus;

/**
 * Đại diện một lần nhận diện ảnh. Bản ghi PENDING, PROCESSING và DONE được dùng để đếm quota.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(
		name = "scan_requests",
		indexes = {
				@Index(name = "idx_scan_requests_user_created", columnList = "user_id, created_at"),
				@Index(name = "idx_scan_requests_status", columnList = "status"),
				@Index(name = "idx_scan_requests_created", columnList = "created_at"),
				@Index(name = "idx_scan_requests_status_created", columnList = "status, created_at, id")
		}
)
public class ScanRequest extends BaseTimeEntity {

	/** ID của job, đồng thời gửi sang AI qua X-Request-Id để đối chiếu log. */
	@Id
	@Column(length = 36)
	private String id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	/** Key ảnh tải lên MinIO. Luồng multipart cũ để trống vì nhận bytes qua request. */
	@Column(name = "object_key", length = 512)
	private String objectKey;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private ScanStatus status;

	@Enumerated(EnumType.STRING)
	@Column(name = "error_code", length = 40)
	private ScanErrorCode errorCode;

	@Column(name = "error_message", length = 1000)
	private String errorMessage;

	/**
	 * Lưu các detection của AI dưới dạng JSON. Từ điển được tra lúc đọc, nên kết quả cũ cũng thấy mục từ bổ sung sau đó.
	 */
	@Column(name = "result_json", columnDefinition = "LONGTEXT")
	private String resultJson;

	@Column(name = "model_version", length = 100)
	private String modelVersion;

	@Column(name = "detection_count")
	private Integer detectionCount;

	/** Thời gian AI chạy model, chưa tính thời gian chờ trong hàng đợi AI. */
	@Column(name = "processing_time_ms")
	private Long processingTimeMs;

	@Column(name = "started_at")
	private Instant startedAt;

	@Column(name = "finished_at")
	private Instant finishedAt;

	/** Bảo vệ khi worker và sweeper cùng chốt job. Bên ghi sau gặp lỗi phiên bản. */
	@Version
	private Long version;
}

