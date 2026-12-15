package vn.ptit.snapvocab.mission.service;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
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
import vn.ptit.snapvocab.mission.domain.MissionTemplate;
import vn.ptit.snapvocab.mission.domain.dto.MissionTemplateDTO;
import vn.ptit.snapvocab.mission.domain.enumeration.MissionCategory;
import vn.ptit.snapvocab.mission.domain.enumeration.MissionEligibilityRule;
import vn.ptit.snapvocab.mission.domain.enumeration.MissionErrorCode;
import vn.ptit.snapvocab.mission.domain.enumeration.MissionTriggerEvent;
import vn.ptit.snapvocab.mission.exception.MissionException;
import vn.ptit.snapvocab.mission.repository.MissionTemplateRepository;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemStatus;
import vn.ptit.snapvocab.shop.repository.ShopItemRepository;
import vn.ptit.snapvocab.shop.service.Economy;

/**
 * Quản lý danh mục nhiệm vụ. Mỗi lượt ghi khóa toàn bộ danh mục, áp dụng sửa đổi rồi kiểm tra lại điều kiện đủ bộ nhiệm vụ.
 * Hai admin sửa hai mẫu khác nhau cũng phải lần lượt đi qua kiểm tra này.
 */
@Service
@RequiredArgsConstructor
public class AdminMissionTemplateService {

	static final int CODE_MAX = 64;
	static final int NAME_MAX = 100;
	static final int DESCRIPTION_MAX = 255;
	static final Set<Integer> QUIZ_SIZES = Set.of(5, 10, 20);

	private static final Set<String> CREATE_FIELDS = Set.of("code", "name", "description", "nameEn", "descriptionEn",
			"category", "triggerEvent", "minQuizAccuracyPercent", "quizRequestedCount", "targetValue", "rewardCoin", "rewardXp",
			"rewardItemCode", "rewardItemFallbackCoin", "weight", "eligibilityRule");
	private static final Set<String> PATCH_FIELDS = Stream.concat(CREATE_FIELDS.stream(), Stream.of("isActive"))
			.collect(Collectors.toUnmodifiableSet());
	private static final Form NEW_TEMPLATE = new Form(null, null, null, null, null, null, null, null, null, null,
			null, null, null, null, 1, MissionEligibilityRule.NONE, false);

	/** Đưa các trường đã thay đổi vào audit theo thứ tự trên form. */
	static final List<String> AUDIT_FIELDS = List.of("code", "name", "description", "nameEn", "descriptionEn",
			"category", "triggerEvent",
			"minQuizAccuracyPercent", "quizRequestedCount", "targetValue", "rewardCoin", "rewardXp", "rewardItemCode",
			"rewardItemFallbackCoin", "weight", "eligibilityRule", "isActive");

	private final MissionTemplateRepository repository;
	private final ShopItemRepository shopItemRepository;
	private final ObjectMapper objectMapper;
	private final AdminAuditService audit;

	/** Dữ liệu sửa mẫu dùng cùng tên JSON với MissionTemplateDTO. */
	record Form(String code, String name, String description, String nameEn, String descriptionEn,
			MissionCategory category,
			MissionTriggerEvent triggerEvent, Integer minQuizAccuracyPercent, Integer quizRequestedCount,
			Integer targetValue, Integer rewardCoin, Integer rewardXp, String rewardItemCode,
			Integer rewardItemFallbackCoin, Integer weight, MissionEligibilityRule eligibilityRule,
			@JsonProperty("isActive") Boolean isActive) {
	}

	public record Violation(String field, MissionErrorCode code, String message) {
	}

	// Đọc danh mục mẫu.

	/** Lấy danh sách mẫu nhiệm vụ cho admin, có thể lọc theo trạng thái và danh mục. */
	@Transactional(readOnly = true)
	public List<MissionTemplateDTO> list(Boolean active, String category) {
		MissionCategory filter = category == null || category.isBlank() ? null : parseCategory(category);
		// Danh mục nhỏ nên lấy toàn bộ rồi lọc trong bộ nhớ.
		return repository.findAllByOrderById().stream()
				.filter(t -> active == null || active.equals(t.getActive()))
				.filter(t -> filter == null || filter == t.getCategory())
				.map(MissionTemplateDTO::of)
				.toList();
	}

	/** Đọc cấu hình mẫu nhiệm vụ và phiên bản để admin mở form chỉnh sửa. */
	@Transactional(readOnly = true)
	public MissionTemplateDTO get(Long id) {
		return MissionTemplateDTO.of(repository.findById(id).orElseThrow(() -> notFound(id)));
	}

	// Tạo và sửa mẫu.

	/** Mẫu mới bắt đầu ở trạng thái tắt. Dùng PATCH riêng để bật sau khi hoàn tất cấu hình. */
	@Transactional
	public MissionTemplateDTO create(JsonNode body) {
		List<MissionTemplate> catalog = repository.lockCatalog();
		if (body == null || !body.isObject()) {
			throw invalid("body", "JSON object required");
		}
		ObjectNode request = body.deepCopy();
		String reason = AuditReason.check(AuditReason.take(request), false, null, null);
		Form form = merge(NEW_TEMPLATE, request, CREATE_FIELDS);
		List<Violation> v = validate(form, true);
		if (form.code() != null && catalog.stream().anyMatch(t -> t.getCode().equals(form.code()))) {
			v.add(new Violation("code", MissionErrorCode.MISSION_TEMPLATE_CODE_EXISTS,
					"code " + form.code() + " is already used"));
		}
		throwIfAny(v);
		MissionTemplate template = MissionTemplate.builder().code(form.code()).active(false).build();
		apply(form, template);
		MissionTemplate saved = repository.saveAndFlush(template);
		audit.record(AuditAction.MISSION_TEMPLATE_CREATED, target(saved),
				AuditDiff.of(objectMapper, null, formOf(saved), AUDIT_FIELDS), reason, null, saved.getVersion());
		return MissionTemplateDTO.of(saved);
	}

	/** Sửa mẫu theo phiên bản hiện tại rồi kiểm tra tập mẫu sau thay đổi và ghi audit. */
	@Transactional
	public MissionTemplateDTO patch(Long id, JsonNode body) {
		List<MissionTemplate> catalog = repository.lockCatalog();
		MissionTemplate template = catalog.stream().filter(t -> t.getId().equals(id)).findFirst()
				.orElseThrow(() -> notFound(id));
		if (body == null || !body.isObject()) {
			throw invalid("body", "JSON object required");
		}
		JsonNode version = body.get("version");
		if (version == null || !version.isIntegralNumber()) {
			throw invalid("version", "version is required");
		}
		if (body.has("code")) {
			throw new MissionException(MissionErrorCode.FIELD_LOCKED, MissionErrorCode.FIELD_LOCKED.getStatus(),
					"code is immutable", Map.of("fields", List.of("code")));
		}
		if (version.asLong() != template.getVersion()) {
			throw new MissionException(MissionErrorCode.VERSION_CONFLICT, MissionErrorCode.VERSION_CONFLICT.getStatus(),
					"Template was modified by someone else; reload it", Map.of("currentVersion", template.getVersion()));
		}
		ObjectNode patch = body.deepCopy();
		patch.remove("version");
		String reason = AuditReason.take(patch);
		Form before = formOf(template);
		Form form = merge(before, patch, PATCH_FIELDS);
		List<Violation> v = validate(form, patch.has("rewardItemCode") || activating(template, form));
		throwIfAny(v);
		int[] rangeBefore = MissionTracker.dailyCoinRange(active(catalog));
		apply(form, template);
		template.setActive(form.isActive());
		// So dữ liệu sau khi chuẩn hóa. Nếu nội dung giống bản đã lưu thì không ghi thêm DB hoặc audit.
		List<AuditChange> changes = AuditDiff.of(objectMapper, before, formOf(template), AUDIT_FIELDS);
		if (changes.isEmpty()) {
			return MissionTemplateDTO.of(template);
		}
		requireInvariant(catalog);
		String guardrail = rewardGuardrail(rangeBefore, MissionTracker.dailyCoinRange(active(catalog)));
		String why = AuditReason.check(reason, guardrail != null, AuditReason.DAILY_REWARD_OVER_CAP, guardrail);
		MissionTemplate saved;
		try {
			saved = repository.saveAndFlush(template);
		} catch (ObjectOptimisticLockingFailureException e) {
			throw new MissionException(MissionErrorCode.VERSION_CONFLICT, MissionErrorCode.VERSION_CONFLICT.getStatus(),
					"Template " + id + " was modified concurrently; reload it", null);
		}
		AuditAction action = before.isActive().equals(saved.getActive()) ? AuditAction.MISSION_TEMPLATE_UPDATED
				: saved.getActive() ? AuditAction.MISSION_TEMPLATE_ENABLED : AuditAction.MISSION_TEMPLATE_DISABLED;
		audit.record(action, target(saved), changes, why, guardrail, saved.getVersion());
		return MissionTemplateDTO.of(saved);
	}

	/**
	 * Yêu cầu lý do khi thay đổi làm trần thưởng coin tăng vượt mức {@link Economy#APPROVED_DAILY_COIN}.
	 * Sửa văn bản không làm mức thưởng tăng thì dùng được kể cả danh mục hiện đã vượt mức đó.
	 */
	static String rewardGuardrail(int[] before, int[] after) {
		if (after == null || after[1] <= Economy.APPROVED_DAILY_COIN || (before != null && after[1] <= before[1])) {
			return null;
		}
		String range = after[0] == after[1] ? String.valueOf(after[1]) : after[0] + "–" + after[1];
		return "Thưởng mỗi ngày lên %s Coin, vượt mức %d Coin/ngày đã duyệt.".formatted(range, Economy.APPROVED_DAILY_COIN);
	}

	private static List<MissionTemplate> active(List<MissionTemplate> catalog) {
		return catalog.stream().filter(MissionTemplate::getActive).toList();
	}

	private static AuditTarget target(MissionTemplate t) {
		return AuditTarget.of(AuditTargetType.MISSION_TEMPLATE, t.getId(), t.getName(), t.getCode());
	}

	// Kiểm tra cấu hình và điều kiện giao đủ nhiệm vụ.

	/**
	 * Kiểm tra cấu hình sau thay đổi. Chỉ kiểm tra item trong Shop khi đặt item mới, đổi item hoặc bật mẫu.
	 * Item bị lưu trữ sau đó không chặn việc sửa trường khác hay tắt mẫu.
	 */
	private List<Violation> validate(Form f, boolean checkRewardItem) {
		List<Violation> v = new ArrayList<>();
		text(v, "code", f.code(), CODE_MAX);
		text(v, "name", f.name(), NAME_MAX);
		text(v, "description", f.description(), DESCRIPTION_MAX);
		maxLength(v, "nameEn", f.nameEn(), NAME_MAX);
		maxLength(v, "descriptionEn", f.descriptionEn(), DESCRIPTION_MAX);
		required(v, "category", f.category());
		required(v, "triggerEvent", f.triggerEvent());
		required(v, "eligibilityRule", f.eligibilityRule());
		required(v, "isActive", f.isActive());
		min(v, "targetValue", f.targetValue(), 1);
		min(v, "weight", f.weight(), 1);
		min(v, "rewardCoin", f.rewardCoin(), 0);
		min(v, "rewardXp", f.rewardXp(), 0);
		if (f.minQuizAccuracyPercent() != null && (f.minQuizAccuracyPercent() < 1 || f.minQuizAccuracyPercent() > 100)) {
			v.add(violation("minQuizAccuracyPercent", "1..100 or null"));
		}
		if (f.quizRequestedCount() != null && !QUIZ_SIZES.contains(f.quizRequestedCount())) {
			v.add(violation("quizRequestedCount", "5, 10, 20 or null"));
		}
		if (f.triggerEvent() != null && f.triggerEvent() != MissionTriggerEvent.QUIZ_COMPLETED
				&& f.quizRequestedCount() != null) {
			v.add(violation("quizRequestedCount", "quiz filters require triggerEvent QUIZ_COMPLETED"));
		}
		if (f.triggerEvent() != null && f.triggerEvent() != MissionTriggerEvent.QUIZ_COMPLETED
				&& f.triggerEvent() != MissionTriggerEvent.PRONUNCIATION_PRACTICED
				&& f.minQuizAccuracyPercent() != null) {
			v.add(violation("minQuizAccuracyPercent",
					"accuracy filter requires QUIZ_COMPLETED or PRONUNCIATION_PRACTICED"));
		}
		String item = f.rewardItemCode();
		if ((item == null) != (f.rewardItemFallbackCoin() == null)) {
			v.add(violation("rewardItemFallbackCoin", "rewardItemCode and rewardItemFallbackCoin go together"));
		} else if (f.rewardItemFallbackCoin() != null && f.rewardItemFallbackCoin() < 0) {
			v.add(violation("rewardItemFallbackCoin", ">= 0"));
		}
		if (item == null && (f.rewardCoin() == null || f.rewardCoin() <= 0) && (f.rewardXp() == null || f.rewardXp() <= 0)) {
			v.add(violation("rewardCoin", "needs Coin, XP or a reward item"));
		}
		if (item != null && checkRewardItem && shopItemRepository.findByCode(item)
				.filter(i -> i.getStatus() == ShopItemStatus.PUBLISHED).isEmpty()) {
			v.add(new Violation("rewardItemCode", MissionErrorCode.REWARD_ITEM_NOT_ELIGIBLE,
					"shop item " + item + " does not exist or is not PUBLISHED"));
		}
		return v;
	}

	/**
	 * Kiểm tra danh mục dưới khóa để mỗi nhóm người học có thể nhận đủ nhiệm vụ.
	 * Cho phép danh mục chưa có mẫu nào bật để admin có thể tạo nội dung trước khi đưa vào sử dụng.
	 */
	private static void requireInvariant(List<MissionTemplate> catalog) {
		List<MissionTemplate> active = catalog.stream().filter(MissionTemplate::getActive).toList();
		if (!active.isEmpty() && !MissionTracker.satisfiesInvariant(active)) {
			throw new MissionException(MissionErrorCode.MISSION_POOL_INSUFFICIENT, HttpStatus.CONFLICT,
					"Change would leave the active catalog below the §4.2 invariant", null);
		}
	}

	private static boolean activating(MissionTemplate t, Form f) {
		return !t.getActive() && Boolean.TRUE.equals(f.isActive());
	}

	private static void text(List<Violation> v, String field, String value, int max) {
		if (value == null || value.isBlank() || value.length() > max) {
			v.add(violation(field, "1.." + max + " characters, not blank"));
		}
	}

	/** The optional English twin: null or blank is fine (the app then shows the Vietnamese). */
	private static void maxLength(List<Violation> v, String field, String value, int max) {
		if (value != null && value.strip().length() > max) {
			v.add(violation(field, "at most " + max + " characters"));
		}
	}

	private static void required(List<Violation> v, String field, Object value) {
		if (value == null) {
			v.add(violation(field, "required"));
		}
	}

	private static void min(List<Violation> v, String field, Integer value, int min) {
		if (value == null || value < min) {
			v.add(violation(field, "required, >= " + min));
		}
	}

	private static void throwIfAny(List<Violation> v) {
		if (!v.isEmpty()) {
			Violation first = v.get(0);
			throw new MissionException(first.code(), first.code().getStatus(), first.field() + ": " + first.message(),
					Map.of("errors", v));
		}
	}

	// Ghép dữ liệu sửa và chuẩn bị audit.

	/** Áp dụng trường client gửi lên trạng thái hiện tại. Từ chối trường lạ và trường do server quản lý. */
	private Form merge(Form base, JsonNode body, Set<String> allowed) {
		if (body == null || !body.isObject()) {
			throw invalid("body", "JSON object required");
		}
		List<Violation> unknown = new ArrayList<>();
		body.properties().forEach(e -> {
			if (!allowed.contains(e.getKey())) {
				unknown.add(violation(e.getKey(), "not an editable field"));
			}
		});
		throwIfAny(unknown);
		ObjectNode merged = objectMapper.valueToTree(base);
		merged.setAll((ObjectNode) body);
		try {
			return objectMapper.treeToValue(merged, Form.class);
		} catch (JsonProcessingException e) {
			String field = e instanceof JsonMappingException m && !m.getPath().isEmpty()
					? m.getPath().get(0).getFieldName() : "body";
			throw invalid(field, "wrong value type");
		}
	}

	static Form formOf(MissionTemplate t) {
		return new Form(t.getCode(), t.getName(), t.getDescription(), t.getNameEn(), t.getDescriptionEn(),
				t.getCategory(), t.getTriggerEvent(),
				t.getMinQuizAccuracyPercent(), t.getQuizRequestedCount(), t.getTargetValue(), t.getRewardCoin(),
				t.getRewardXp(), t.getRewardItemCode(), t.getRewardItemFallbackCoin(), t.getWeight(),
				t.getEligibilityRule(), t.getActive());
	}

	/** Chuyển các giá trị đã kiểm tra vào entity. Lớp gọi chịu trách nhiệm đặt mã và trạng thái bật. */
	private static void apply(Form f, MissionTemplate t) {
		t.setName(f.name().trim());
		t.setDescription(f.description().trim());
		t.setNameEn(blankToNull(f.nameEn()));
		t.setDescriptionEn(blankToNull(f.descriptionEn()));
		t.setCategory(f.category());
		t.setTriggerEvent(f.triggerEvent());
		t.setMinQuizAccuracyPercent(f.minQuizAccuracyPercent());
		t.setQuizRequestedCount(f.quizRequestedCount());
		t.setTargetValue(f.targetValue());
		t.setRewardCoin(f.rewardCoin());
		t.setRewardXp(f.rewardXp());
		t.setRewardItemCode(f.rewardItemCode());
		t.setRewardItemFallbackCoin(f.rewardItemFallbackCoin());
		t.setWeight(f.weight());
		t.setEligibilityRule(f.eligibilityRule());
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}

	private static MissionCategory parseCategory(String value) {
		return Arrays.stream(MissionCategory.values()).filter(c -> c.name().equals(value)).findFirst()
				.orElseThrow(() -> invalid("category", "must be one of " + Arrays.toString(MissionCategory.values())));
	}

	private static Violation violation(String field, String message) {
		return new Violation(field, MissionErrorCode.VALIDATION_ERROR, message);
	}

	private static MissionException invalid(String field, String message) {
		return new MissionException(MissionErrorCode.VALIDATION_ERROR, HttpStatus.BAD_REQUEST, field + ": " + message,
				Map.of("errors", List.of(violation(field, message))));
	}

	private static MissionException notFound(Long id) {
		return new MissionException(MissionErrorCode.MISSION_TEMPLATE_NOT_FOUND, HttpStatus.NOT_FOUND,
				"Mission template " + id + " not found", null);
	}
}
