package vn.ptit.snapvocab.scan.domain.dto.scan;

import jakarta.validation.constraints.NotBlank;

/** @param objectKey giá trị objectName nhận từ bước xin URL upload. */
public record ScanSubmitRequest(@NotBlank String objectKey) {
}

