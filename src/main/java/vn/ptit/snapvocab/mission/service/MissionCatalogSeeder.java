package vn.ptit.snapvocab.mission.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.ptit.snapvocab.audit.domain.dto.AuditTarget;
import vn.ptit.snapvocab.audit.domain.enumeration.AuditAction;
import vn.ptit.snapvocab.audit.domain.enumeration.AuditTargetType;
import vn.ptit.snapvocab.audit.service.AdminAuditService;
import vn.ptit.snapvocab.audit.service.AuditDiff;
import vn.ptit.snapvocab.mission.domain.MissionTemplate;
import vn.ptit.snapvocab.mission.domain.enumeration.MissionCategory;
import vn.ptit.snapvocab.mission.domain.enumeration.MissionEligibilityRule;
import vn.ptit.snapvocab.mission.domain.enumeration.MissionTriggerEvent;
import vn.ptit.snapvocab.mission.repository.MissionTemplateRepository;

/**
 * Thêm mẫu mặc định còn thiếu theo mã và giữ các mẫu đã lưu.
 * Danh mục chưa bật mẫu nào vẫn cho khởi động và API báo chưa sẵn sàng. Khi có mẫu bật, phải kiểm tra đủ bộ hợp lệ.
 */
@Component
@Slf4j
public class MissionCatalogSeeder implements ApplicationRunner {

	private final MissionTemplateRepository templateRepository;
	private final AdminAuditService audit;
	private final ObjectMapper objectMapper;
	private final TransactionTemplate transaction;

	public MissionCatalogSeeder(MissionTemplateRepository templateRepository, AdminAuditService audit,
			ObjectMapper objectMapper, PlatformTransactionManager transactionManager) {
		this.templateRepository = templateRepository;
		this.audit = audit;
		this.objectMapper = objectMapper;
		this.transaction = new TransactionTemplate(transactionManager);
	}

	@Override
	public void run(ApplicationArguments args) {
		seed(mvpCatalog());
	}

	/** Each new template and its "Hệ thống" audit row (actor null) commit together. */
	void seed(List<MissionTemplate> catalog) {
		for (MissionTemplate template : catalog) {
			if (templateRepository.findByCode(template.getCode()).isEmpty()) {
				transaction.executeWithoutResult(status -> {
					MissionTemplate saved = templateRepository.save(template);
					audit.record(AuditAction.MISSION_TEMPLATE_CREATED,
							AuditTarget.of(AuditTargetType.MISSION_TEMPLATE, saved.getId(), saved.getName(), saved.getCode()),
							AuditDiff.of(objectMapper, null, AdminMissionTemplateService.formOf(saved),
									AdminMissionTemplateService.AUDIT_FIELDS), null, null, saved.getVersion());
				});
			}
		}
		List<MissionTemplate> active = templateRepository.findByActiveTrueOrderById();
		if (active.isEmpty()) {
			log.warn("Daily Mission not activated: no active mission template; GET /api/me/daily-missions answers 503");
		} else if (!MissionTracker.satisfiesInvariant(active)) {
			throw new IllegalStateException("Active mission catalog (" + active.size()
					+ " templates) violates the daily_mission.md §4.2 invariant");
		}
	}

	/** Tên hiển thị của các nhiệm vụ mặc định cho thêm từ, quiz ngắn, quiz đúng hết, học thẻ và lưu từ scan. */
	static List<MissionTemplate> mvpCatalog() {
		return List.of(
				template("ADD_5_WORDS", "Góp Nhặt Từ Mới", "Thêm 5 từ mới có nghĩa", MissionCategory.VOCABULARY,
						MissionTriggerEvent.TOPIC_ITEM_CREATED, null, null, 5, 15, 25, MissionEligibilityRule.NONE),
				template("QUIZ_SCORE_80", "Trí Nhớ Siêu Phàm", "Hoàn thành 1 quiz với độ chính xác ≥ 80%",
						MissionCategory.QUIZ, MissionTriggerEvent.QUIZ_COMPLETED, 80, null, 1, 20, 40,
						MissionEligibilityRule.NONE),
				template("FINISH_2_SHORT_QUIZZES", "Hai Bài Quiz Ngắn", "Hoàn thành 2 quiz 5 câu", MissionCategory.QUIZ,
						MissionTriggerEvent.QUIZ_COMPLETED, null, 5, 2, 15, 30, MissionEligibilityRule.NONE),
				template("PERFECT_MINI_QUIZ", "Quiz Ngắn Hoàn Hảo", "Đạt 100% một quiz 5 câu", MissionCategory.QUIZ,
						MissionTriggerEvent.QUIZ_COMPLETED, 100, 5, 1, 25, 45, MissionEligibilityRule.NONE),
				template("KEEP_DAILY_STREAK", "Giữ Lửa Mỗi Ngày", "Có ít nhất 1 hoạt động học trong ngày",
						MissionCategory.RETENTION, MissionTriggerEvent.LEARNING_ACTIVITY_RECORDED, null, null, 1, 10, 20,
						MissionEligibilityRule.NONE),
				template("USE_XP_BOOSTER", "Tăng Tốc Học Tập", "Kích hoạt 1 XP Booster", MissionCategory.SHOP,
						MissionTriggerEvent.BOOSTER_USED, null, null, 1, 5, 10, MissionEligibilityRule.HAS_IDLE_XP_BOOSTER),
				template("BUY_SHOP_ITEM", "Ghé Thăm Cửa Hàng", "Mua 1 vật phẩm trong Shop", MissionCategory.SHOP,
						MissionTriggerEvent.SHOP_ITEM_PURCHASED, null, null, 1, 5, 10,
						MissionEligibilityRule.HAS_PURCHASABLE_ITEM),
				// Các mẫu có hành động mới chỉ được giao cho app khai báo hỗ trợ trong X-Mission-Triggers.
				template("STUDY_5_CARDS", "Lật Thẻ Mỗi Ngày", "Học hoặc ôn 5 thẻ", MissionCategory.SRS,
						MissionTriggerEvent.SRS_REVIEW_COMPLETED, null, null, 5, 15, 30, MissionEligibilityRule.NONE),
				template("SCAN_SAVE_3_WORDS", "Săn Từ Qua Ảnh", "Lưu 3 từ từ ảnh bạn đã quét", MissionCategory.SCAN,
						MissionTriggerEvent.SCAN_WORD_SAVED, null, null, 3, 10, 20, MissionEligibilityRule.NONE),
				// Thêm mẫu thay thế để tránh lặp nhiệm vụ hôm qua, giữ trần 75 coin mỗi ngày.
				// Giữ ADD_3_WORDS ở trạng thái tắt để app cũ không thường nhận cùng lúc với ADD_5_WORDS khi dùng nhóm mẫu dự phòng.
				inactive(template("ADD_3_WORDS", "Thêm Vài Từ Mới", "Thêm 3 từ mới có nghĩa", MissionCategory.VOCABULARY,
						MissionTriggerEvent.TOPIC_ITEM_CREATED, null, null, 3, 10, 15, MissionEligibilityRule.NONE)),
				template("SCAN_SAVE_5_WORDS", "Thợ Săn Ảnh", "Lưu 5 từ từ ảnh bạn đã quét", MissionCategory.SCAN,
						MissionTriggerEvent.SCAN_WORD_SAVED, null, null, 5, 10, 30, MissionEligibilityRule.NONE),
				template("STUDY_10_CARDS", "Ôn Thẻ Chăm Chỉ", "Học hoặc ôn 10 thẻ", MissionCategory.SRS,
						MissionTriggerEvent.SRS_REVIEW_COMPLETED, null, null, 10, 15, 40,
						MissionEligibilityRule.HAS_STUDY_CARDS_FOR_TARGET),
				template("PRONUNCIATION_5_WORDS", "Luyện Giọng Mỗi Ngày", "Luyện phát âm 5 từ đạt ≥ 70%",
						MissionCategory.PRONUNCIATION, MissionTriggerEvent.PRONUNCIATION_PRACTICED, 70, null, 5, 15, 30,
						MissionEligibilityRule.NONE),
				template("PRONUNCIATION_GOOD_3", "Phát Âm Chuẩn Bản Xứ", "Đạt ≥ 85% cho 3 lượt luyện phát âm",
						MissionCategory.PRONUNCIATION, MissionTriggerEvent.PRONUNCIATION_PRACTICED, 85, null, 3, 15, 40,
						MissionEligibilityRule.NONE));
	}

	private static MissionTemplate inactive(MissionTemplate template) {
		template.setActive(false);
		return template;
	}

	private static MissionTemplate template(String code, String name, String description, MissionCategory category,
			MissionTriggerEvent trigger, Integer minAccuracy, Integer requestedCount, int target, int coin, int xp,
			MissionEligibilityRule rule) {
		return MissionTemplate.builder()
				.code(code)
				.name(name)
				.description(description)
				.category(category)
				.triggerEvent(trigger)
				.minQuizAccuracyPercent(minAccuracy)
				.quizRequestedCount(requestedCount)
				.targetValue(target)
				.rewardCoin(coin)
				.rewardXp(xp)
				.eligibilityRule(rule)
				.active(true)
				.build();
	}
}
