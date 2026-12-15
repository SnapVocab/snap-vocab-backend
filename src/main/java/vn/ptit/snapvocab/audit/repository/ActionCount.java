package vn.ptit.snapvocab.audit.repository;

import vn.ptit.snapvocab.audit.domain.enumeration.AuditAction;

/** SUM có thể trả null khi không có dòng. Đọc null như 0. */
public record ActionCount(AuditAction action, Long count, Long economy, Long guardrail) {
}
