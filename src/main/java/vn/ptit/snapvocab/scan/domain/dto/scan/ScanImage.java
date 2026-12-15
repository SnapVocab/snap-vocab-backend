package vn.ptit.snapvocab.scan.domain.dto.scan;

/**
 * Bytes ảnh và metadata dùng để gửi cho AI, tách khỏi MultipartFile để dùng được với nhiều nguồn ảnh.
 */
public record ScanImage(byte[] bytes, String filename, String contentType) {
}

