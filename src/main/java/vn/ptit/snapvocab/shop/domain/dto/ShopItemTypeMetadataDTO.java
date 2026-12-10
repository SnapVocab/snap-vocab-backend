package vn.ptit.snapvocab.shop.domain.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Builder;
import vn.ptit.snapvocab.shop.domain.enumeration.Behavior;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemStatus;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemType;

/** Thông tin dựng form động, gồm trường chung và cấu hình theo loại vật phẩm. */
public record ShopItemTypeMetadataDTO(List<FieldSpec> commonFields, List<TypeSpec> types) {

	public record TypeSpec(ShopItemType type, Behavior behavior, boolean stackable, Map<String, Object> fixed,
			List<FieldSpec> fields) {
	}

	/**
	 * required áp dụng mỗi lần lưu. requiredToPublish cho phép để trống khi nháp.
	 * editableIn liệt kê trạng thái cho sửa từng trường.
	 */
	@Builder
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record FieldSpec(String name, InputType inputType, boolean required, boolean requiredToPublish,
			Set<ShopItemStatus> editableIn, Long min, Long max, Object defaultValue, String pattern,
			List<String> options, List<String> formats, Long maxBytes, String dimensions) {
	}

	public enum InputType {
		TEXT,
		TEXTAREA,
		NUMBER,
		BOOLEAN,
		DATETIME,
		SELECT,
		IMAGE
	}
}
