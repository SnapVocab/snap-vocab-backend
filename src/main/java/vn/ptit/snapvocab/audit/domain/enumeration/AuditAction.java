package vn.ptit.snapvocab.audit.domain.enumeration;

/**
 * Loại thao tác audit, gắn sẵn phân hệ, loại đối tượng và cờ vòng đời. Thêm giá trị cần cập nhật ràng buộc DB.
 */
public enum AuditAction {
	SHOP_ITEM_CREATED(AuditArea.SHOP, AuditTargetType.SHOP_ITEM, true),
	SHOP_ITEM_UPDATED(AuditArea.SHOP, AuditTargetType.SHOP_ITEM, false),
	SHOP_ITEM_PUBLISHED(AuditArea.SHOP, AuditTargetType.SHOP_ITEM, true),
	SHOP_ITEM_ARCHIVED(AuditArea.SHOP, AuditTargetType.SHOP_ITEM, true),
	SHOP_ITEM_DELETED(AuditArea.SHOP, AuditTargetType.SHOP_ITEM, true),
	MISSION_TEMPLATE_CREATED(AuditArea.MISSIONS, AuditTargetType.MISSION_TEMPLATE, true),
	MISSION_TEMPLATE_UPDATED(AuditArea.MISSIONS, AuditTargetType.MISSION_TEMPLATE, false),
	MISSION_TEMPLATE_ENABLED(AuditArea.MISSIONS, AuditTargetType.MISSION_TEMPLATE, true),
	MISSION_TEMPLATE_DISABLED(AuditArea.MISSIONS, AuditTargetType.MISSION_TEMPLATE, true),
	// Các thao tác chỉnh nội dung, bật hoặc tắt huy hiệu.
	BADGE_UPDATED(AuditArea.BADGES, AuditTargetType.BADGE, false),
	BADGE_ENABLED(AuditArea.BADGES, AuditTargetType.BADGE, true),
	BADGE_DISABLED(AuditArea.BADGES, AuditTargetType.BADGE, true),
	COLLECTION_CREATED(AuditArea.TOPICS, AuditTargetType.COLLECTION, true),
	COLLECTION_UPDATED(AuditArea.TOPICS, AuditTargetType.COLLECTION, false),
	COLLECTION_DELETED(AuditArea.TOPICS, AuditTargetType.COLLECTION, true),
	TOPIC_CREATED(AuditArea.TOPICS, AuditTargetType.TOPIC, true),
	TOPIC_UPDATED(AuditArea.TOPICS, AuditTargetType.TOPIC, false),
	TOPIC_DELETED(AuditArea.TOPICS, AuditTargetType.TOPIC, true),
	TOPIC_HIDDEN(AuditArea.TOPICS, AuditTargetType.TOPIC, true),
	TOPIC_RESTORED(AuditArea.TOPICS, AuditTargetType.TOPIC, true),
	TOPIC_ITEM_ADDED(AuditArea.TOPICS, AuditTargetType.TOPIC, false),
	TOPIC_ITEM_UPDATED(AuditArea.TOPICS, AuditTargetType.TOPIC, false),
	TOPIC_ITEM_DELETED(AuditArea.TOPICS, AuditTargetType.TOPIC, false),
	TOPIC_TEMPLATE_CHANGED(AuditArea.TOPICS, AuditTargetType.TOPIC, false),
	TOPIC_SCHEMA_CHANGED(AuditArea.TOPICS, AuditTargetType.TOPIC, false),
	// Các thao tác sửa template hoặc đặt template mặc định của schema hệ thống.
	CARD_TEMPLATE_UPDATED(AuditArea.TOPICS, AuditTargetType.CARD_TEMPLATE, false),
	CARD_TEMPLATE_DEFAULT_CHANGED(AuditArea.TOPICS, AuditTargetType.CARD_TEMPLATE, true),
	SYSTEM_NOTIFICATION_SENT(AuditArea.NOTIFICATIONS, AuditTargetType.NOTIFICATION, false),
	SYSTEM_NOTIFICATION_REVOKED(AuditArea.NOTIFICATIONS, AuditTargetType.NOTIFICATION, true),
	// Các thao tác đã có sẵn trong enum và ràng buộc DB.
	WORD_CREATED(AuditArea.DICTIONARY, AuditTargetType.WORD, true),
	WORD_UPDATED(AuditArea.DICTIONARY, AuditTargetType.WORD, false),
	WORD_DELETED(AuditArea.DICTIONARY, AuditTargetType.WORD, true),
	WORD_RESTORED(AuditArea.DICTIONARY, AuditTargetType.WORD, true),
	SCAN_LABEL_MAPPED(AuditArea.AI_SCAN, AuditTargetType.SCAN_LABEL, false),
	LEARNER_BANNED(AuditArea.LEARNERS, AuditTargetType.LEARNER, false),
	LEARNER_UNBANNED(AuditArea.LEARNERS, AuditTargetType.LEARNER, false),
	LEARNER_PASSWORD_RESET_SENT(AuditArea.LEARNERS, AuditTargetType.LEARNER, false);

	private final AuditArea area;
	private final AuditTargetType targetType;
	/** Nhóm thao tác vòng đời dùng trong bảng tóm tắt. */
	private final boolean lifecycle;

	AuditAction(AuditArea area, AuditTargetType targetType, boolean lifecycle) {
		this.area = area;
		this.targetType = targetType;
		this.lifecycle = lifecycle;
	}

	public AuditArea getArea() {
		return area;
	}

	public AuditTargetType getTargetType() {
		return targetType;
	}

	public boolean isLifecycle() {
		return lifecycle;
	}

	/** Chỉ sửa giá hoặc thưởng trên bản ghi hiện hữu mới thuộc nhóm thay đổi giá và thưởng. */
	public boolean isCreateOrDelete() {
		return name().endsWith("_CREATED") || name().endsWith("_DELETED");
	}
}
