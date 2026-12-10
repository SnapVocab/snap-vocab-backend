package vn.ptit.snapvocab.scan.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Một nhãn đã lọc của job DONE. Admin thống kê bằng các cột này thay vì phải đọc result_json.
 */
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(
		name = "scan_detections",
		indexes = {
				@Index(name = "idx_scan_detections_created", columnList = "created_at"),
				@Index(name = "idx_scan_detections_label", columnList = "label, created_at"),
				@Index(name = "idx_scan_detections_scan", columnList = "scan_request_id")
		}
)
public class ScanDetection {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "scan_request_id", nullable = false, length = 36)
	private String scanRequestId;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	/** Dùng thời điểm tạo của job để lọc detection theo cùng mốc thời gian. */
	@Column(name = "created_at", nullable = false)
	private Instant createdAt;

	/** Lưu chữ thường để khớp cách tra của ScanResultAssembler. */
	@Column(nullable = false, length = 120)
	private String label;

	@Column(length = 120)
	private String headword;

	@Column(nullable = false, length = 10)
	private String reliability;

	/** Nhãn hoặc từ chính có trong từ điển lúc job hoàn tất. */
	@Column(name = "has_word", nullable = false)
	private boolean hasWord;
}
