package vn.ptit.snapvocab.share.dto;

/** includeImages cho biết có sao chép ảnh không. Null giữ tùy chọn đang lưu. */
public record ShareSettingsRequest(Boolean includeImages) {
}
