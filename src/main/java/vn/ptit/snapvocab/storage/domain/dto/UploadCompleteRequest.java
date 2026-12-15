package vn.ptit.snapvocab.storage.domain.dto;

import vn.ptit.snapvocab.storage.domain.enumeration.UploadPurpose;

/**
 * Yêu cầu xác nhận sau khi client đã tải ảnh lên bằng URL có chữ ký.
 *
 * @param objectName object key do bước xin URL trả về, ví dụ {@code public/avatars/7c1.jpg}.
 * @param purpose mục đích sử dụng file, ví dụ {@code AVATAR} để gắn ảnh vào hồ sơ.
 */
public record UploadCompleteRequest(String objectName, UploadPurpose purpose) {

}

