package vn.ptit.snapvocab.storage.domain.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Thông tin để client tải file trực tiếp lên kho lưu trữ bằng PUT.
 * Ví dụ ảnh {@code avatar.jpg} được gửi với {@code image/jpeg}, sau đó client giữ
 * {@code objectName} để báo hoàn tất cho backend.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PresignedUploadResponse {
    /** URL PUT có chữ ký và thời hạn. */
    private String uploadUrl;
    /** Khóa của file trong bucket, dùng trong yêu cầu xác nhận hoặc tạo job scan. */
    private String objectName;
    /** Kiểu nội dung client dùng khi gửi file, ví dụ {@code image/jpeg}. */
    private String contentType;
    /** Thời điểm URL hết hạn, tính bằng mili giây từ Unix epoch. */
    private long expiredAt;
}

