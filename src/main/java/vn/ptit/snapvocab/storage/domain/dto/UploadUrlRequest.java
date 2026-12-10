package vn.ptit.snapvocab.storage.domain.dto;

/**
 * Yêu cầu lấy URL tải ảnh đại diện lên kho lưu trữ.
 * Backend dùng đuôi file để chọn kiểu nội dung và tạo object key mới.
 *
 * @param fileName tên file trên thiết bị, ví dụ {@code avatar.jpg}.
 */
public record UploadUrlRequest(String fileName) {}

