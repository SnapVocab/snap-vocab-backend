package vn.ptit.snapvocab.badge.domain.dto;

import java.time.Instant;

/** Số user đã kích hoạt, đạt ngưỡng nhưng chưa có huy hiệu, tính tại calculatedAt. */
public record RefillEstimateDTO(long eligibleCount, Instant calculatedAt, Long version) {
}
