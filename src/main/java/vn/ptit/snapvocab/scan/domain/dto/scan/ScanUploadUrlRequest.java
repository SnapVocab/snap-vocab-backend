package vn.ptit.snapvocab.scan.domain.dto.scan;

import jakarta.validation.constraints.NotBlank;

/**
 * @param contentType kiểu ảnh image/jpeg, image/png hoặc image/webp. App dùng chính kiểu này trong request PUT.
 */
public record ScanUploadUrlRequest(@NotBlank String contentType) {
}

