package vn.ptit.snapvocab.scan.service;

import java.util.List;
import org.springframework.web.multipart.MultipartFile;
import vn.ptit.snapvocab.common.dto.PaginationObject;
import vn.ptit.snapvocab.scan.domain.dto.scan.ScanHistoryItemDTO;
import vn.ptit.snapvocab.scan.domain.dto.scan.ScanQuotaDTO;
import vn.ptit.snapvocab.scan.domain.dto.scan.ScanResultDTO;
import vn.ptit.snapvocab.scan.domain.dto.scan.ScanStatusDTO;
import vn.ptit.snapvocab.scan.domain.dto.scan.ScanSubmitResponse;
import vn.ptit.snapvocab.storage.domain.dto.PresignedUploadResponse;

/** Các thao tác mobile dùng để xin URL upload, yêu cầu scan, theo dõi và đọc lịch sử. */
public interface ScanService {

	/**
	 * Luồng multipart cũ nhận ảnh và giữ request chờ AI trả kết quả.
	 * @deprecated Dùng {@link #createUploadUrl}, {@link #submit} và {@link #getStatus}.
	 */
	@Deprecated
	ScanResultDTO scanImage(MultipartFile image);

	/** Bước 1: ký URL PUT cho object key dưới {@code scans/{userId}/}. */
	PresignedUploadResponse createUploadUrl(String contentType);

	/** Bước 2: giữ lượt, xếp hàng và trả ngay ID của job. */
	ScanSubmitResponse submit(String objectKey);

	/** Bước 3: poll đến khi DONE hoặc FAILED. Job của người khác trả lỗi không tìm thấy. */
	ScanStatusDTO getStatus(String requestId);

	ScanQuotaDTO getQuota();

	/** Lấy lịch sử scan của người gọi, mới nhất trước. {@code page} bắt đầu từ 0. */
	PaginationObject<List<ScanHistoryItemDTO>> getHistory(int page, int size);
}

