package vn.ptit.snapvocab.audit.domain.dto;

import com.fasterxml.jackson.databind.JsonNode;

/** Một trường thay đổi, kèm giá trị JSON trước và sau để trang admin hiển thị. */
public record AuditChange(String field, JsonNode before, JsonNode after) {
}
