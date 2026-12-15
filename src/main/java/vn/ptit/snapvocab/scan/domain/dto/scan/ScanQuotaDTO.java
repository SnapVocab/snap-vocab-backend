package vn.ptit.snapvocab.scan.domain.dto.scan;

import java.time.Instant;

/** @param resetAt mốc nửa đêm kế tiếp theo múi giờ cấu hình, khi used về 0. */
public record ScanQuotaDTO(int limit, int used, int remaining, Instant resetAt) {
}

