package vn.ptit.snapvocab.scan.domain.dto.scan;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import vn.ptit.snapvocab.scan.domain.enumeration.ScanErrorCode;
import vn.ptit.snapvocab.scan.domain.enumeration.ScanStatus;

/**
 * Kết quả khi app poll requestId. Trường result có khi DONE và errorCode có khi FAILED.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScanStatusDTO {

	private String requestId;
	private ScanStatus status;
	private ScanErrorCode errorCode;
	private Instant createdAt;
	private Instant finishedAt;
	private String imageUrl;
	private ScanResultDTO result;
}

