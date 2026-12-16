package vn.ptit.snapvocab.shop.service;

import static java.util.Map.entry;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.ptit.snapvocab.audit.domain.dto.AuditChange;
import vn.ptit.snapvocab.audit.domain.dto.AuditTarget;
import vn.ptit.snapvocab.audit.domain.enumeration.AuditAction;
import vn.ptit.snapvocab.audit.domain.enumeration.AuditTargetType;
import vn.ptit.snapvocab.audit.service.AdminAuditService;
import vn.ptit.snapvocab.audit.service.AuditDiff;
import vn.ptit.snapvocab.audit.service.AuditReason;
import vn.ptit.snapvocab.common.dto.Meta;
import vn.ptit.snapvocab.common.dto.PaginationObject;
import vn.ptit.snapvocab.storage.domain.dto.PresignedUploadResponse;
import vn.ptit.snapvocab.storage.service.StorageService;
import vn.ptit.snapvocab.shop.domain.ShopItem;
import vn.ptit.snapvocab.shop.domain.dto.AdminShopItemDTO;
import vn.ptit.snapvocab.shop.domain.dto.ShopItemForm;
import vn.ptit.snapvocab.shop.domain.dto.ShopItemTypeMetadataDTO;
import vn.ptit.snapvocab.shop.domain.dto.ShopItemTypeMetadataDTO.FieldSpec;
import vn.ptit.snapvocab.shop.domain.dto.ShopItemTypeMetadataDTO.InputType;
import vn.ptit.snapvocab.shop.domain.dto.ShopItemTypeMetadataDTO.TypeSpec;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopErrorCode;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemStatus;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemType;
import vn.ptit.snapvocab.shop.exception.ShopException;
import vn.ptit.snapvocab.shop.repository.ShopItemRepository;

/** Quản lý trạng thái item từ DRAFT đến PUBLISHED và ARCHIVED, gồm quyền sửa trường theo trạng thái. */
@Service
@RequiredArgsConstructor
public class AdminShopService {

	// Các giới hạn dữ liệu của form tạo và sửa item.
	static final int MAX_PAGE_SIZE = 100;
	static final long PRICE_MIN = 1;
	static final long PRICE_MAX = 100_000;
	static final int DURATION_MIN = 5;
	static final int DURATION_MAX = 180;
	static final int DURATION_DEFAULT = 30;
	static final int MAX_QUANTITY_MIN = 1;
	static final int MAX_QUANTITY_MAX = 10;
	static final int MAX_QUANTITY_DEFAULT = 5;
	// Giới hạn số lượt giữ streak có thể sở hữu để thời gian nghỉ được bảo vệ vẫn có điểm dừng.
	static final int FREEZE_MAX_QUANTITY_MIN = 1;
	static final int FREEZE_MAX_QUANTITY_MAX = 5;
	static final int FREEZE_MAX_QUANTITY_DEFAULT = 2;
	static final int NAME_MAX = 100;
	static final int DESCRIPTION_MAX = 500;
	static final Pattern CODE = Pattern.compile("^[A-Z][A-Z0-9_]{2,63}$");
	static final String ASSET_PREFIX = "public/shop/";
	static final Pattern ASSET_KEY = Pattern.compile("^public/shop/[A-Za-z0-9-]+\\.(png|webp)$");
	static final List<String> ASSET_FORMATS = List.of("png", "webp");
	static final long ICON_MAX_BYTES = 200 * 1024;
	static final long FRAME_MAX_BYTES = 300 * 1024;
	static final long CARD_FRAME_MAX_BYTES = 500 * 1024;
	/**
	 * Mỗi khung thẻ có một vùng nội dung, lấy góc trên bên trái ảnh làm gốc tọa độ.
	 * Client dựng nội dung theo cùng quy tắc, nên hai bên cần dùng cùng hệ tọa độ.
	 */
	static final Map<String, Object> CARD_FRAME_CONTRACT = Map.of("aspectRatio", "3:4", "designWidth", 1080,
			"designHeight", 1440, "contentWindow", Map.of("x", 0.09, "y", 0.09, "width", 0.82, "height", 0.82));

	private static final Set<ShopItemStatus> DRAFT_ONLY = EnumSet.of(ShopItemStatus.DRAFT);
	private static final Set<ShopItemStatus> UNTIL_ARCHIVED = EnumSet.of(ShopItemStatus.DRAFT, ShopItemStatus.PUBLISHED);
	private static final Set<ShopItemStatus> ALWAYS = EnumSet.allOf(ShopItemStatus.class);

	/** Khai báo trạng thái cho phép sửa từng field. Dùng cho mã FIELD_LOCKED và metadata của form. */
	static final Map<String, Set<ShopItemStatus>> EDITABLE_IN = Map.ofEntries(
			entry("code", DRAFT_ONLY), entry("type", DRAFT_ONLY),
			entry("frameAssetKey", DRAFT_ONLY), entry("boostDurationMinutes", DRAFT_ONLY),
			entry("name", ALWAYS), entry("description", ALWAYS),
			entry("nameEn", ALWAYS), entry("descriptionEn", ALWAYS), entry("iconKey", ALWAYS), entry("sortOrder", ALWAYS),
			entry("price", UNTIL_ARCHIVED), entry("purchasable", UNTIL_ARCHIVED), entry("availableFrom", UNTIL_ARCHIVED),
			entry("availableUntil", UNTIL_ARCHIVED), entry("maxQuantity", UNTIL_ARCHIVED));

	/** Chỉ điền các field mà loại item cho phép. Field ngoài loại để null. */
	private static final Map<ShopItemType, List<String>> TYPE_FIELDS = Map.of(
			ShopItemType.AVATAR_FRAME, List.of("frameAssetKey"),
			ShopItemType.CARD_FRAME, List.of("frameAssetKey"),
			ShopItemType.XP_BOOSTER, List.of("boostDurationMinutes", "maxQuantity"),
			ShopItemType.STREAK_FREEZE, List.of("maxQuantity"));

	private static final ShopItemForm NEW_ITEM = new ShopItemForm(null, null, null, null, null, null, null, false, null, null,
			null, 0, null, null, null);

	/** Ghi chênh lệch vào audit theo thứ tự trường trên form. */
	static final List<String> AUDIT_FIELDS = List.of("code", "type", "name", "description", "nameEn",
			"descriptionEn", "iconKey", "purchasable",
			"price", "availableFrom", "availableUntil", "sortOrder", "frameAssetKey", "boostDurationMinutes",
			"maxQuantity");
	static final List<String> DELETE_FIELDS = List.of("name", "type", "price", "status");

	private final ShopItemRepository repository;
	private final StorageService storageService;
	private final ShopMapper mapper;
	private final ObjectMapper objectMapper;
	private final AdminAuditService audit;
	private final PriceGuardrail priceGuardrail;

	// Đọc danh mục và cấu hình form.

	/** Lọc danh mục cửa hàng theo trạng thái, loại và từ khóa rồi phân trang. */
	@Transactional(readOnly = true)
	public PaginationObject<List<AdminShopItemDTO>> list(String status, String type, String q, int page, int size) {
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
			throw invalid("page", ShopErrorCode.VALIDATION_ERROR, "page >= 0 and 1 <= size <= " + MAX_PAGE_SIZE);
		}
		// Dấu phần trăm và gạch dưới trong q được hiểu là ký tự đại diện của LIKE.
		String pattern = q == null || q.isBlank() ? null : "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
		Page<ShopItem> result = repository.search(parseFilter(ShopItemStatus.class, "status", status),
				parseFilter(ShopItemType.class, "type", type), pattern,
				PageRequest.of(page, size, Sort.by(Sort.Order.desc("updatedAt"), Sort.Order.desc("id"))));
		return PaginationObject.<List<AdminShopItemDTO>>builder()
				.data(result.getContent().stream().map(this::toDto).toList())
				.meta(Meta.builder()
						.page((long) page)
						.size((long) size)
						.total(result.getTotalElements())
						.pages((long) result.getTotalPages())
						.build())
				.build();
	}

	/** Đọc item và thông tin cấu hình dùng cho form admin. */
	@Transactional(readOnly = true)
	public AdminShopItemDTO get(Long id) {
		return toDto(find(id));
	}

	/** Trả quy tắc và kiểu dữ liệu để trang admin dựng form theo từng loại item. */
	@Transactional(readOnly = true)
	public ShopItemTypeMetadataDTO itemTypes() {
		List<FieldSpec> common = List.of(
				spec("code", InputType.TEXT).required(true).requiredToPublish(true).pattern(CODE.pattern()).build(),
				spec("type", InputType.SELECT).required(true).requiredToPublish(true)
						.options(Arrays.stream(ShopItemType.values()).map(Enum::name).toList()).build(),
				spec("name", InputType.TEXT).required(true).requiredToPublish(true).min(1L).max((long) NAME_MAX).build(),
				spec("description", InputType.TEXTAREA).max((long) DESCRIPTION_MAX).build(),
				// English twins: optional, blank means the app shows the Vietnamese.
				spec("nameEn", InputType.TEXT).max((long) NAME_MAX).build(),
				spec("descriptionEn", InputType.TEXTAREA).max((long) DESCRIPTION_MAX).build(),
				// Booster và lượt giữ streak cần icon khi đăng bán. Khung có thể dùng chính hình khung.
				spec("iconKey", InputType.IMAGE).requiredToPublish(true).formats(ASSET_FORMATS).maxBytes(ICON_MAX_BYTES)
						.dimensions("square, >= 256x256").build(),
				spec("purchasable", InputType.BOOLEAN).required(true).requiredToPublish(true).defaultValue(false).build(),
				spec("price", InputType.NUMBER).min(PRICE_MIN).max(PRICE_MAX).build(),
				spec("availableFrom", InputType.DATETIME).build(),
				spec("availableUntil", InputType.DATETIME).build(),
				spec("sortOrder", InputType.NUMBER).required(true).requiredToPublish(true).min(0L).defaultValue(0).build());

		List<TypeSpec> types = List.of(
				new TypeSpec(ShopItemType.AVATAR_FRAME, ShopItemType.AVATAR_FRAME.getBehavior(),
						ShopItemType.AVATAR_FRAME.isStackable(), Map.of(),
						List.of(spec("frameAssetKey", InputType.IMAGE).required(true).requiredToPublish(true)
								.formats(ASSET_FORMATS).maxBytes(FRAME_MAX_BYTES).dimensions("512x512, transparent")
								.build())),
				new TypeSpec(ShopItemType.CARD_FRAME, ShopItemType.CARD_FRAME.getBehavior(),
						ShopItemType.CARD_FRAME.isStackable(), CARD_FRAME_CONTRACT,
						List.of(spec("frameAssetKey", InputType.IMAGE).required(true).requiredToPublish(true)
								.formats(ASSET_FORMATS).maxBytes(CARD_FRAME_MAX_BYTES)
								.dimensions("1080x1440, transparent content window").build())),
				new TypeSpec(ShopItemType.XP_BOOSTER, ShopItemType.XP_BOOSTER.getBehavior(),
						ShopItemType.XP_BOOSTER.isStackable(),
						Map.of("multiplier", ShopItemType.XP_BOOSTER_MULTIPLIER),
						List.of(spec("boostDurationMinutes", InputType.NUMBER).required(true).requiredToPublish(true)
										.min((long) DURATION_MIN).max((long) DURATION_MAX).defaultValue(DURATION_DEFAULT).build(),
								spec("maxQuantity", InputType.NUMBER).required(true).requiredToPublish(true)
										.min((long) MAX_QUANTITY_MIN).max((long) MAX_QUANTITY_MAX)
										.defaultValue(MAX_QUANTITY_DEFAULT).build())),
				new TypeSpec(ShopItemType.STREAK_FREEZE, ShopItemType.STREAK_FREEZE.getBehavior(),
						ShopItemType.STREAK_FREEZE.isStackable(), Map.of(),
						List.of(spec("maxQuantity", InputType.NUMBER).required(true).requiredToPublish(true)
								.min((long) FREEZE_MAX_QUANTITY_MIN).max((long) FREEZE_MAX_QUANTITY_MAX)
								.defaultValue(FREEZE_MAX_QUANTITY_DEFAULT).build())));
		return new ShopItemTypeMetadataDTO(common, types);
	}

	private static FieldSpec.FieldSpecBuilder spec(String name, InputType inputType) {
		return FieldSpec.builder().name(name).inputType(inputType).editableIn(EDITABLE_IN.get(name));
	}

	// Tạo, cập nhật và đổi trạng thái vật phẩm.

	/** Tạo item trong danh mục sau khi kiểm tra dữ liệu hiển thị, giá và cấu hình theo loại. */
	@Transactional
	public AdminShopItemDTO create(JsonNode body) {
		ObjectNode request = objectBody(body);
		String reason = AuditReason.take(request);
		ShopItemForm form = merge(NEW_ITEM, request, false);
		validate(form, null, false);
		String guardrail = guardrail(null, form);
		String why = AuditReason.check(reason, guardrail != null, AuditReason.PRICE_OUT_OF_BAND, guardrail);
		ShopItem item = ShopItem.builder().status(ShopItemStatus.DRAFT).build();
		apply(form, item);
		ShopItem saved = save(item);
		audit.record(AuditAction.SHOP_ITEM_CREATED, target(saved), AuditDiff.of(objectMapper, null, form, AUDIT_FIELDS),
				why, guardrail, saved.getVersion());
		return toDto(saved);
	}

	/** Kiểm tra các trường được phép sửa ở trạng thái hiện tại trước khi cập nhật item. */
	@Transactional
	public AdminShopItemDTO update(Long id, JsonNode body) {
		ShopItem item = find(id);
		ObjectNode request = objectBody(body);
		String reason = AuditReason.take(request);
		JsonNode version = request.get("version");
		if (version == null || !version.isIntegralNumber()) {
			throw invalid("version", ShopErrorCode.VALIDATION_ERROR, "version is required");
		}
		if (version.asLong() != item.getVersion()) {
			throw new ShopException(ShopErrorCode.VERSION_CONFLICT, "Item was modified by someone else; reload it",
					Map.of("currentVersion", item.getVersion()));
		}
		ShopItemForm current = formOf(item);
		ShopItemForm next = merge(current, request, true);

		ObjectNode before = objectMapper.valueToTree(current);
		ObjectNode after = objectMapper.valueToTree(next);
		List<String> locked = EDITABLE_IN.keySet().stream()
				.filter(field -> !before.get(field).equals(after.get(field)))
				.filter(field -> !EDITABLE_IN.get(field).contains(item.getStatus()))
				.sorted()
				.toList();
		if (!locked.isEmpty()) {
			throw new ShopException(ShopErrorCode.FIELD_LOCKED, "Fields locked while " + item.getStatus() + ": " + locked,
					Map.of("fields", locked, "status", item.getStatus()));
		}
		// Khi item đã công bố hoặc lưu trữ, dữ liệu icon vẫn phải hợp lệ theo cấu hình.
		validate(next, item.getId(), item.getStatus() != ShopItemStatus.DRAFT);
		List<AuditChange> changes = AuditDiff.of(objectMapper, current, next, AUDIT_FIELDS);
		if (changes.isEmpty()) {
			return toDto(item);
		}
		String guardrail = AuditDiff.touches(changes, "price", "purchasable") ? guardrail(item.getId(), next) : null;
		String why = AuditReason.check(reason, guardrail != null, AuditReason.PRICE_OUT_OF_BAND, guardrail);
		apply(next, item);
		ShopItem saved = save(item);
		audit.record(AuditAction.SHOP_ITEM_UPDATED, target(saved), changes, why, guardrail, saved.getVersion());
		return toDto(saved);
	}

	/** Kiểm tra giới hạn giá khi item bắt đầu ảnh hưởng đến giá mua của người học. */
	@Transactional
	public AdminShopItemDTO publish(Long id, String reason) {
		ShopItem item = find(id);
		requireStatus(item, ShopItemStatus.DRAFT, "publish");
		ShopItemForm form = formOf(item);
		validate(form, item.getId(), true);
		// Chỉ cho một item giữ streak đang bán vì giới hạn sở hữu tính theo từng item.
		if (item.getType() == ShopItemType.STREAK_FREEZE
				&& repository.existsByTypeAndStatusAndIdNot(ShopItemType.STREAK_FREEZE, ShopItemStatus.PUBLISHED, id)) {
			throw invalid("type", ShopErrorCode.INVALID_SHOP_ITEM_CONFIG, "only one STREAK_FREEZE item can be PUBLISHED");
		}
		String guardrail = guardrail(item.getId(), form);
		String why = AuditReason.check(reason, guardrail != null, AuditReason.PRICE_OUT_OF_BAND, guardrail);
		item.setStatus(ShopItemStatus.PUBLISHED);
		item.setPublishedAt(Economy.now());
		ShopItem saved = save(item);
		audit.record(AuditAction.SHOP_ITEM_PUBLISHED, target(saved),
				List.of(AuditDiff.change(objectMapper, "status", ShopItemStatus.DRAFT, ShopItemStatus.PUBLISHED)),
				why, guardrail, saved.getVersion());
		return toDto(saved);
	}

	/**
	 * Ngừng bán vĩnh viễn và giữ quyền sở hữu, trang bị hoặc kích hoạt của item đã có.
	 * Admin phải nhập lý do lưu trữ.
	 */
	@Transactional
	public AdminShopItemDTO archive(Long id, String reason) {
		ShopItem item = find(id);
		requireStatus(item, ShopItemStatus.PUBLISHED, "archive");
		String why = AuditReason.check(reason, true, AuditReason.ARCHIVE, null);
		List<AuditChange> changes = new ArrayList<>(
				List.of(AuditDiff.change(objectMapper, "status", ShopItemStatus.PUBLISHED, ShopItemStatus.ARCHIVED)));
		if (Boolean.TRUE.equals(item.getPurchasable())) {
			changes.add(AuditDiff.change(objectMapper, "purchasable", true, false));
		}
		item.setStatus(ShopItemStatus.ARCHIVED);
		item.setPurchasable(false);
		ShopItem saved = save(item);
		audit.record(AuditAction.SHOP_ITEM_ARCHIVED, target(saved), changes, why, null, saved.getVersion());
		return toDto(saved);
	}

	/** Chỉ xóa hẳn bản nháp. Bản nháp chưa từng bán hay dùng làm thưởng nên chưa có người sở hữu. */
	@Transactional
	public void delete(Long id) {
		ShopItem item = find(id);
		if (item.getStatus() != ShopItemStatus.DRAFT) {
			throw new ShopException(ShopErrorCode.ITEM_CANNOT_BE_DELETED,
					"Only DRAFT items can be deleted; archive a " + item.getStatus() + " item instead",
					Map.of("status", item.getStatus()));
		}
		AuditTarget target = target(item);
		Map<String, Object> snapshot = new LinkedHashMap<>();
		snapshot.put("name", item.getName());
		snapshot.put("type", item.getType());
		snapshot.put("price", item.getPrice());
		snapshot.put("status", item.getStatus());
		Long version = item.getVersion();
		try {
			repository.delete(item);
			repository.flush();
		} catch (ObjectOptimisticLockingFailureException e) {
			throw concurrentModification(id);
		}
		audit.record(AuditAction.SHOP_ITEM_DELETED, target, AuditDiff.of(objectMapper, snapshot, null, DELETE_FIELDS),
				null, null, version);
	}

	/** Ký URL PUT cho icon hoặc khung dưới public/shop/. */
	public PresignedUploadResponse assetUploadUrl(String fileName) {
		String ext = fileName == null ? "" : fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
		String contentType = switch (ext) {
			case "png" -> "image/png";
			case "webp" -> "image/webp";
			default -> throw invalid("fileName", ShopErrorCode.VALIDATION_ERROR, "Only PNG or WebP assets are allowed");
		};
		return storageService.createUploadUrl(ASSET_PREFIX + UUID.randomUUID() + "." + ext, contentType);
	}

	// Kiểm tra dữ liệu nhập và giới hạn nghiệp vụ.

	public record Violation(String field, ShopErrorCode code, String message) {
	}

	/**
	 * Mỗi lần lưu kiểm tra cấu trúc, giới hạn và cấu hình theo loại.
	 * Khi đăng bán hoặc sửa item ngoài DRAFT, kiểm tra cả icon và object đã upload.
	 * Trả toàn bộ vi phạm. Vi phạm đầu tiên quyết định mã lỗi chung.
	 */
	private void validate(ShopItemForm f, Long id, boolean publishing) {
		List<Violation> v = new ArrayList<>();
		long selfId = id == null ? -1L : id;

		if (f.code() == null || !CODE.matcher(f.code()).matches()) {
			v.add(new Violation("code", ShopErrorCode.VALIDATION_ERROR, "must match " + CODE.pattern()));
		} else if (repository.existsByCodeAndIdNot(f.code(), selfId)) {
			v.add(new Violation("code", ShopErrorCode.SHOP_ITEM_CODE_EXISTS, "code " + f.code() + " is already used"));
		}
		ShopItemType type = parseEnum(ShopItemType.class, f.type());
		if (type == null) {
			v.add(new Violation("type", ShopErrorCode.VALIDATION_ERROR,
					"must be one of " + Arrays.toString(ShopItemType.values())));
		}
		if (f.name() == null || f.name().isBlank() || f.name().length() > NAME_MAX) {
			v.add(new Violation("name", ShopErrorCode.VALIDATION_ERROR, "1.." + NAME_MAX + " characters, not blank"));
		}
		if (f.description() != null && f.description().length() > DESCRIPTION_MAX) {
			v.add(new Violation("description", ShopErrorCode.VALIDATION_ERROR, "at most " + DESCRIPTION_MAX + " characters"));
		}
		if (f.nameEn() != null && f.nameEn().strip().length() > NAME_MAX) {
			v.add(new Violation("nameEn", ShopErrorCode.VALIDATION_ERROR, "at most " + NAME_MAX + " characters"));
		}
		if (f.descriptionEn() != null && f.descriptionEn().strip().length() > DESCRIPTION_MAX) {
			v.add(new Violation("descriptionEn", ShopErrorCode.VALIDATION_ERROR, "at most " + DESCRIPTION_MAX + " characters"));
		}
		// Khung tự hiển thị hình trên avatar hoặc thẻ, nên icon là tùy chọn. Nếu có thì vẫn kiểm tra.
		boolean iconRequired = publishing && (type == null || !type.isEquippable());
		checkAsset(v, "iconKey", f.iconKey(), ICON_MAX_BYTES, iconRequired, publishing, ShopErrorCode.VALIDATION_ERROR);
		if (f.purchasable() == null) {
			v.add(new Violation("purchasable", ShopErrorCode.VALIDATION_ERROR, "required"));
		}
		if (f.price() != null && (f.price() < PRICE_MIN || f.price() > PRICE_MAX)) {
			v.add(new Violation("price", ShopErrorCode.INVALID_PRICE, PRICE_MIN + ".." + PRICE_MAX + " coin"));
		} else if (f.price() == null && Boolean.TRUE.equals(f.purchasable())) {
			v.add(new Violation("price", ShopErrorCode.INVALID_PRICE, "required when purchasable"));
		}
		if (f.availableFrom() != null && f.availableUntil() != null && !f.availableFrom().isBefore(f.availableUntil())) {
			v.add(new Violation("availableUntil", ShopErrorCode.INVALID_AVAILABILITY_WINDOW,
					"must be after availableFrom"));
		}
		if (f.sortOrder() == null || f.sortOrder() < 0) {
			v.add(new Violation("sortOrder", ShopErrorCode.VALIDATION_ERROR, "required, >= 0"));
		}
		if (type != null) {
			validateTypeConfig(v, type, f, publishing);
		}

		if (!v.isEmpty()) {
			Violation first = v.get(0);
			throw new ShopException(first.code(), first.field() + ": " + first.message(), Map.of("errors", v));
		}
	}

	private void validateTypeConfig(List<Violation> v, ShopItemType type, ShopItemForm f, boolean publishing) {
		Map<String, Object> config = new LinkedHashMap<>();
		config.put("frameAssetKey", f.frameAssetKey());
		config.put("boostDurationMinutes", f.boostDurationMinutes());
		config.put("maxQuantity", f.maxQuantity());
		List<String> own = TYPE_FIELDS.get(type);
		config.forEach((field, value) -> {
			if (value != null && !own.contains(field)) {
				v.add(new Violation(field, ShopErrorCode.INVALID_SHOP_ITEM_CONFIG, "must be null for " + type));
			}
		});

		switch (type) {
			case AVATAR_FRAME -> checkAsset(v, "frameAssetKey", f.frameAssetKey(), FRAME_MAX_BYTES, true, publishing,
					ShopErrorCode.INVALID_SHOP_ITEM_CONFIG);
			case CARD_FRAME -> checkAsset(v, "frameAssetKey", f.frameAssetKey(), CARD_FRAME_MAX_BYTES, true, publishing,
					ShopErrorCode.INVALID_SHOP_ITEM_CONFIG);
			case XP_BOOSTER -> {
				checkRange(v, "boostDurationMinutes", f.boostDurationMinutes(), DURATION_MIN, DURATION_MAX);
				checkRange(v, "maxQuantity", f.maxQuantity(), MAX_QUANTITY_MIN, MAX_QUANTITY_MAX);
			}
			case STREAK_FREEZE -> checkRange(v, "maxQuantity", f.maxQuantity(), FREEZE_MAX_QUANTITY_MIN,
					FREEZE_MAX_QUANTITY_MAX);
		}
	}

	private static void checkRange(List<Violation> v, String field, Integer value, int min, int max) {
		if (value == null || value < min || value > max) {
			v.add(new Violation(field, ShopErrorCode.INVALID_SHOP_ITEM_CONFIG, "required, " + min + ".." + max));
		}
	}

	/**
	 * Key phải do luồng upload admin cấp. Bản nháp có thể lưu khi ảnh đang tải, còn lúc đăng bán phải kiểm tra tồn tại và dung lượng.
	 * Kích thước pixel và độ trong suốt do client quản trị kiểm tra.
	 */
	private void checkAsset(List<Violation> v, String field, String key, long maxBytes, boolean required,
			boolean publishing, ShopErrorCode code) {
		if (key == null) {
			if (required) {
				v.add(new Violation(field, code, "required"));
			}
			return;
		}
		if (!ASSET_KEY.matcher(key).matches()) {
			v.add(new Violation(field, code, "must be a key issued by /api/admin/shop/assets/upload-url"));
			return;
		}
		if (publishing) {
			Optional<Long> size = storageService.sizeOf(key);
			if (size.isEmpty()) {
				v.add(new Violation(field, code, "asset has not been uploaded"));
			} else if (size.get() > maxBytes) {
				v.add(new Violation(field, code, "asset exceeds " + maxBytes / 1024 + " KB"));
			}
		}
	}

	// Ghép trường cập nhật và dựng kết quả.

	/** Sao chép body để tách reason trước khi ghép các trường có thể sửa. */
	private static ObjectNode objectBody(JsonNode body) {
		if (body == null || !body.isObject()) {
			throw invalid("body", ShopErrorCode.VALIDATION_ERROR, "JSON object required");
		}
		return ((ObjectNode) body).deepCopy();
	}

	/** Kiểm tra giới hạn giá trên form đã hợp lệ trước khi sửa entity. Truy vấn danh mục có thể kích hoạt flush. */
	private String guardrail(Long id, ShopItemForm f) {
		return priceGuardrail.check(id, ShopItemType.valueOf(f.type()), f.purchasable(), f.price()).orElse(null);
	}

	private static AuditTarget target(ShopItem item) {
		return AuditTarget.of(AuditTargetType.SHOP_ITEM, item.getId(), item.getName(), item.getCode());
	}

	/** Áp dụng các trường có trong body. Từ chối trường lạ hoặc do server quản lý. */
	private ShopItemForm merge(ShopItemForm base, JsonNode body, boolean allowVersion) {
		if (body == null || !body.isObject()) {
			throw invalid("body", ShopErrorCode.VALIDATION_ERROR, "JSON object required");
		}
		ObjectNode merged = objectMapper.valueToTree(base);
		List<Violation> unknown = new ArrayList<>();
		body.properties().forEach(e -> {
			if (EDITABLE_IN.containsKey(e.getKey())) {
				merged.set(e.getKey(), e.getValue());
			} else if (!(allowVersion && e.getKey().equals("version"))) {
				unknown.add(new Violation(e.getKey(), ShopErrorCode.VALIDATION_ERROR, "not an editable field"));
			}
		});
		if (!unknown.isEmpty()) {
			throw new ShopException(ShopErrorCode.VALIDATION_ERROR, "Unknown or server-managed fields",
					Map.of("errors", unknown));
		}
		try {
			return objectMapper.treeToValue(merged, ShopItemForm.class);
		} catch (JsonProcessingException e) {
			String field = e instanceof JsonMappingException m && !m.getPath().isEmpty()
					? m.getPath().get(0).getFieldName() : "body";
			throw invalid(field, ShopErrorCode.VALIDATION_ERROR, "wrong value type");
		}
	}

	private static ShopItemForm formOf(ShopItem i) {
		return new ShopItemForm(i.getCode(), i.getType().name(), i.getName(), i.getDescription(), i.getNameEn(),
				i.getDescriptionEn(), i.getIconKey(),
				i.getPurchasable(), i.getPrice(), i.getAvailableFrom(), i.getAvailableUntil(), i.getSortOrder(),
				i.getFrameAssetKey(),
				i.getBoostDurationMinutes(), i.getMaxQuantity());
	}

	/** Đưa dữ liệu form vào entity sau khi đã chạy {@link #validate}. */
	private static void apply(ShopItemForm f, ShopItem item) {
		item.setCode(f.code());
		item.setType(ShopItemType.valueOf(f.type()));
		item.setName(f.name());
		item.setDescription(f.description());
		item.setNameEn(blankToNull(f.nameEn()));
		item.setDescriptionEn(blankToNull(f.descriptionEn()));
		item.setIconKey(f.iconKey());
		item.setPurchasable(f.purchasable());
		item.setPrice(f.price());
		item.setAvailableFrom(f.availableFrom());
		item.setAvailableUntil(f.availableUntil());
		item.setSortOrder(f.sortOrder());
		item.setFrameAssetKey(f.frameAssetKey());
		item.setBoostDurationMinutes(f.boostDurationMinutes());
		item.setMaxQuantity(f.maxQuantity());
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}

	/** JPA {@code @Version} phát hiện bản ghi đã bị admin khác thay đổi sau thời điểm đọc. */
	private ShopItem save(ShopItem item) {
		try {
			return repository.saveAndFlush(item);
		} catch (ObjectOptimisticLockingFailureException e) {
			throw concurrentModification(item.getId());
		}
	}

	private ShopItem find(Long id) {
		return repository.findById(id).orElseThrow(
				() -> new ShopException(ShopErrorCode.SHOP_ITEM_NOT_FOUND, "Shop item " + id + " not found"));
	}

	private static void requireStatus(ShopItem item, ShopItemStatus required, String action) {
		if (item.getStatus() != required) {
			throw new ShopException(ShopErrorCode.INVALID_STATUS_TRANSITION,
					"Cannot " + action + " a " + item.getStatus() + " item",
					Map.of("status", item.getStatus(), "requiredStatus", required));
		}
	}

	private static ShopException concurrentModification(Long id) {
		return new ShopException(ShopErrorCode.VERSION_CONFLICT, "Item " + id + " was modified concurrently; reload it");
	}

	private static ShopException invalid(String field, ShopErrorCode code, String message) {
		return new ShopException(code, field + ": " + message, Map.of("errors", List.of(new Violation(field, code, message))));
	}

	private static <E extends Enum<E>> E parseEnum(Class<E> type, String value) {
		return Arrays.stream(type.getEnumConstants()).filter(c -> c.name().equals(value)).findFirst().orElse(null);
	}

	private static <E extends Enum<E>> E parseFilter(Class<E> type, String field, String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		E parsed = parseEnum(type, value);
		if (parsed == null) {
			throw invalid(field, ShopErrorCode.VALIDATION_ERROR,
					"must be one of " + Arrays.toString(type.getEnumConstants()));
		}
		return parsed;
	}

	private AdminShopItemDTO toDto(ShopItem i) {
		return new AdminShopItemDTO(i.getId(), i.getVersion(), i.getCode(), i.getType(), i.getType().getBehavior(),
				i.getName(), i.getDescription(), i.getNameEn(), i.getDescriptionEn(), i.getIconKey(),
				mapper.url(i.getIconKey()), i.getStatus(),
				Boolean.TRUE.equals(i.getPurchasable()), i.getPrice(), i.getAvailableFrom(), i.getAvailableUntil(),
				i.getSortOrder(), i.getFrameAssetKey(), mapper.url(i.getFrameAssetKey()),
				i.getBoostDurationMinutes(), i.getMaxQuantity(),
				i.getType() == ShopItemType.XP_BOOSTER ? ShopItemType.XP_BOOSTER_MULTIPLIER : null,
				i.getPublishedAt(), i.getCreatedAt(), i.getUpdatedAt());
	}
}
