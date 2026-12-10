package vn.ptit.snapvocab.mission.service;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import vn.ptit.snapvocab.mission.domain.UserDailyMission;
import vn.ptit.snapvocab.mission.domain.UserDailyMissionClaim;
import vn.ptit.snapvocab.mission.domain.dto.DailyMissionsDTO;
import vn.ptit.snapvocab.mission.domain.dto.MissionClaimResultDTO;
import vn.ptit.snapvocab.mission.domain.enumeration.DailyMissionStatus;
import vn.ptit.snapvocab.mission.domain.enumeration.MissionErrorCode;
import vn.ptit.snapvocab.mission.domain.enumeration.MissionTriggerEvent;
import vn.ptit.snapvocab.mission.exception.MissionException;
import vn.ptit.snapvocab.mission.repository.UserDailyMissionClaimRepository;
import vn.ptit.snapvocab.mission.repository.UserDailyMissionRepository;
import vn.ptit.snapvocab.shop.domain.ShopItem;
import vn.ptit.snapvocab.shop.domain.enumeration.CoinSourceType;
import vn.ptit.snapvocab.shop.repository.ShopItemRepository;
import vn.ptit.snapvocab.shop.service.Economy;
import vn.ptit.snapvocab.shop.service.ShopRewardService;
import vn.ptit.snapvocab.shop.service.ShopRewardService.RewardGrant;
import vn.ptit.snapvocab.shop.service.WalletService;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.xp.domain.XpSourceType;
import vn.ptit.snapvocab.xp.service.XpService;

/** API đọc bộ nhiệm vụ hằng ngày và nhận thưởng của người học. */
@Service
@Slf4j
public class DailyMissionService {

	private final UserRepository userRepository;
	private final UserDailyMissionRepository missionRepository;
	private final UserDailyMissionClaimRepository claimRepository;
	private final MissionTracker tracker;
	private final WalletService walletService;
	private final XpService xpService;
	private final ShopRewardService rewardService;
	private final ShopItemRepository shopItemRepository;
	private final EntityManager entityManager;
	private final TransactionTemplate transaction;

	public DailyMissionService(UserRepository userRepository, UserDailyMissionRepository missionRepository,
			UserDailyMissionClaimRepository claimRepository, MissionTracker tracker, WalletService walletService,
			XpService xpService, ShopRewardService rewardService, ShopItemRepository shopItemRepository,
			EntityManager entityManager, PlatformTransactionManager transactionManager) {
		this.userRepository = userRepository;
		this.missionRepository = missionRepository;
		this.claimRepository = claimRepository;
		this.tracker = tracker;
		this.walletService = walletService;
		this.xpService = xpService;
		this.rewardService = rewardService;
		this.shopItemRepository = shopItemRepository;
		this.entityManager = entityManager;
		this.transaction = new TransactionTemplate(transactionManager);
		this.transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
	}

	/**
	 * Lấy năm nhiệm vụ hôm nay, gán bộ nếu đây là lần đầu trong ngày. Bước đọc này không tăng tiến độ.
	 * Ẩn nhiệm vụ có trigger mà phiên bản app đang gọi chưa hỗ trợ, chẳng hạn bộ đã được gán từ máy khác dùng app mới hơn
	 *
	 */
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public DailyMissionsDTO getToday(Long userId) {
		Economy.lockUser(userRepository, userId);
		Instant now = Economy.now();
		LocalDate today = MissionTracker.missionDate(now);
		if (tracker.ensureAssigned(userId, today, now) == MissionTracker.Assignment.POOL_INSUFFICIENT) {
			throw new MissionException(MissionErrorCode.MISSION_POOL_INSUFFICIENT, "Daily missions are unavailable");
		}
		Set<MissionTriggerEvent> renderable = MissionTracker.clientTriggers();
		return new DailyMissionsDTO(today, MissionTracker.ZONE.getId(), now,
				today.plusDays(1).atStartOfDay(MissionTracker.ZONE).toInstant(),
				missionRepository.findByUserIdAndMissionDateOrderBySlot(userId, today).stream()
						.filter(m -> renderable.contains(m.getTriggerEvent()))
						.map(m -> DailyMissionsDTO.Mission.of(m, itemName(m.getRewardItemCode())))
						.toList());
	}

	/** Đọc phần item thưởng để app hiển thị. Nhiệm vụ không có item trả null. */
	private String itemName(String itemCode) {
		return itemCode == null ? null : shopItemRepository.findByCode(itemCode).map(ShopItem::getName).orElse(null);
	}

	/**
	 * Trả thưởng một lần cho nhiệm vụ đã hoàn thành trong ngày.
	 * Coin, XP, item, biên nhận và trạng thái commit cùng nhau. Nhiệm vụ đã nhận thưởng trả lại biên nhận cũ dù key khác.
	 */
	public MissionClaimResultDTO claim(Long userId, Long missionId, String idempotencyKey) {
		String key = Economy.requireKey(idempotencyKey);
		try {
			return transaction.execute(status -> doClaim(userId, missionId, key));
		} catch (DataIntegrityViolationException e) {
			// Transaction trước đã rollback. Đọc lại dữ liệu đã commit để xử lý lượt nhận đồng thời.
			log.info("Mission claim {}:{} hit a constraint, re-evaluating: {}", missionId, key,
					e.getMostSpecificCause().getMessage());
			entityManager.clear();
			return transaction.execute(status -> doClaim(userId, missionId, key));
		}
	}

	/** Khóa user và nhiệm vụ để kiểm tra lại hạn nhận, trả thưởng và lưu biên nhận. */
	private MissionClaimResultDTO doClaim(Long userId, Long missionId, String key) {
		User user = Economy.lockUser(userRepository, userId);
		UserDailyMission mission = missionRepository.findOwnedForUpdate(missionId, userId)
				.orElseThrow(() -> new MissionException(MissionErrorCode.MISSION_NOT_FOUND,
						"Mission " + missionId + " not found"));
		// Kiểm tra key này có bị dùng cho một nhiệm vụ khác của cùng user không.
		UserDailyMissionClaim byKey = claimRepository.findByUserIdAndIdempotencyKey(userId, key).orElse(null);
		if (byKey != null && !byKey.getUserDailyMission().getId().equals(mission.getId())) {
			throw new MissionException(MissionErrorCode.IDEMPOTENCY_KEY_REUSED,
					"Idempotency-Key was already used to claim another mission");
		}
		// Nếu đã nhận, lấy biên nhận cũ thay vì cộng coin, XP hoặc item thêm một lần.
		// Ví dụ app bị timeout sau khi nhận 20 coin. Lần gọi lại đọc biên nhận chứa 20 coin, ví của user không tăng thêm.
		if (mission.getStatus() == DailyMissionStatus.CLAIMED) {
			UserDailyMissionClaim claim = claimRepository.findByUserDailyMissionId(mission.getId()).orElseThrow();
			return result(mission, claim, user, true);
		}
		// So hạn nhận thưởng sau khi lấy khóa. Request gửi lúc 23:59:59 có thể hết hạn nếu chờ qua 00:00.
		Instant now = Economy.now();
		if (mission.getMissionDate().isBefore(MissionTracker.missionDate(now))) {
			throw new MissionException(MissionErrorCode.MISSION_EXPIRED, "Mission " + missionId + " has expired");
		}
		if (mission.getStatus() == DailyMissionStatus.IN_PROGRESS) {
			throw new MissionException(MissionErrorCode.MISSION_NOT_COMPLETED,
					"Mission " + missionId + " is not completed");
		}

		String eventKey = "MISSION_REWARD:" + mission.getId();
		if (mission.getRewardCoin() > 0) {
			walletService.apply(user, mission.getRewardCoin(), CoinSourceType.MISSION_REWARD, mission.getId().toString(),
					mission.getName(), eventKey);
		}
		if (mission.getRewardXp() > 0) {
			// XP thưởng của nhiệm vụ không áp dụng hệ số booster.
			xpService.award(userId, XpSourceType.MISSION_REWARD, mission.getRewardXp(), eventKey);
		}
		RewardGrant grant = mission.getRewardItemCode() == null
				? new RewardGrant(0, 0)
				: rewardService.grantShopItemReward(userId, mission.getRewardItemCode(), 1,
						mission.getRewardItemFallbackCoin(), CoinSourceType.MISSION_REWARD, eventKey + ":ITEM");
		// Chốt số thưởng thực nhận vào biên nhận để lần gửi lại trả đúng kết quả đã cấp.
		UserDailyMissionClaim claim = claimRepository.save(UserDailyMissionClaim.builder()
				.userDailyMission(mission)
				.user(user)
				.idempotencyKey(key)
				.rewardCoin(mission.getRewardCoin())
				.rewardXp(mission.getRewardXp())
				.rewardItemCode(mission.getRewardItemCode())
				.grantedItemQuantity(grant.grantedQuantity())
				.fallbackCoin(grant.fallbackCoin())
				.build());
		mission.setStatus(DailyMissionStatus.CLAIMED);
		mission.setClaimedAt(now);
		return result(mission, claim, user, false);
	}

	private MissionClaimResultDTO result(UserDailyMission mission, UserDailyMissionClaim claim, User user,
			boolean replayed) {
		return new MissionClaimResultDTO(mission.getId(), mission.getStatus(),
				MissionClaimResultDTO.Granted.of(claim, itemName(claim.getRewardItemCode())), user.getCoin(), user.getExp(),
				replayed);
	}
}
