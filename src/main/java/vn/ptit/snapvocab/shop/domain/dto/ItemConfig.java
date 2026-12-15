package vn.ptit.snapvocab.shop.domain.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Cấu hình theo loại vật phẩm. Khung có frameUrl, booster có hệ số, thời lượng và giới hạn, lượt giữ streak có giới hạn số lượng.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ItemConfig(String frameUrl, Integer multiplier, Integer durationMinutes,
		Integer maxQuantity) {
}
