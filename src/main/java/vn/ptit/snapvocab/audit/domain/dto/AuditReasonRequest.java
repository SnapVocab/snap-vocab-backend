package vn.ptit.snapvocab.audit.domain.dto;

/** Body chứa lý do cho các thao tác không có form chỉnh sửa, ví dụ mở bán hoặc lưu trữ. */
public record AuditReasonRequest(String reason) {
}
