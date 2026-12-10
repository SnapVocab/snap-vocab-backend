package vn.ptit.snapvocab.scan.domain.dto.scan;

import java.util.List;

/**
 * Dữ liệu ghi vào result_json khi job DONE, gồm các khung nhận diện và hệ tọa độ của ảnh.
 * Thông tin từ điển được ghép khi đọc kết quả.
 */
public record ScanDetectionsDTO(int imageWidth, int imageHeight, List<DetectionDTO> detections) {
}

