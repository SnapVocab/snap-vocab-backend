package vn.ptit.snapvocab.storage.service;

import java.util.Optional;
import vn.ptit.snapvocab.storage.domain.dto.PresignedUploadResponse;
import vn.ptit.snapvocab.storage.domain.enumeration.UploadPurpose;

/** Các thao tác trên storage được dùng chung cho avatar, scan và tài nguyên hiển thị. */
public interface StorageService {

	/** Tạo key dưới public/avatars/ và ký URL PUT để app upload ảnh đại diện. */
	PresignedUploadResponse createUploadUrl(String fileName);

	/** Ký URL PUT cho key do lớp gọi chọn. Client upload với đúng {@code contentType} đã khai báo. */
	PresignedUploadResponse createUploadUrl(String objectName, String contentType);

	/** Tạo URL public hoặc CDN ổn định cho key public/. Với object riêng tư, ký URL GET có thời hạn. */
	String createDownloadUrl(String objectName);

	boolean exists(String objectName);

	/** Đọc kích thước theo byte. Trả rỗng nếu object không tồn tại. */
	Optional<Long> sizeOf(String objectName);

	byte[] download(String objectName);

	void delete(String objectName);

	String confirmUpload(String objectName, UploadPurpose purpose);
}

