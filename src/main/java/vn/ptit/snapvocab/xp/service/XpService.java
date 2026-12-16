package vn.ptit.snapvocab.xp.service;

import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.ptit.snapvocab.common.util.LocalizedText;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.domain.Level;
import vn.ptit.snapvocab.user.repository.LevelRepository;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.common.exception.ResourceNotFoundException;
import vn.ptit.snapvocab.xp.domain.dto.XpOverviewDTO;
import vn.ptit.snapvocab.shop.domain.BoosterActivation;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemType;
import vn.ptit.snapvocab.shop.repository.BoosterActivationRepository;
import vn.ptit.snapvocab.shop.service.Economy;
import vn.ptit.snapvocab.xp.domain.ExperienceLog;
import vn.ptit.snapvocab.xp.domain.XpSourceType;
import vn.ptit.snapvocab.xp.repository.ExperienceLogRepository;

/** Mọi luồng cộng XP đi qua {@link #award} để tính booster và chống cộng lại khi request gửi lại. */
@Service
@RequiredArgsConstructor
public class XpService {

	private final UserRepository userRepository;
	private final ExperienceLogRepository experienceLogRepository;
	private final BoosterActivationRepository activationRepository;
	private final LevelRepository levelRepository;
	private final LevelUpService levelUpService;

	/** Lấy cấp cao nhất mà XP hiện tại đã đạt, cấp kế tiếp và 10 lần cộng XP mới nhất. */
	@Transactional(readOnly = true)
	public XpOverviewDTO getOverview(Long userId) {
		User user = userRepository.findById(userId)
				.orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));
		long exp = user.getExp();
		XpOverviewDTO.LevelInfo level = levelRepository.findFirstByRequiredExpLessThanEqualOrderByRequiredExpDesc(exp)
				.map(current -> levelInfo(current, levelRepository
						.findFirstByRequiredExpGreaterThanOrderByRequiredExpAsc(exp).orElse(null), exp))
				.orElse(null);
		return new XpOverviewDTO(exp, level, experienceLogRepository.findTop10ByUserIdOrderByCreatedAtDesc(userId)
				.stream()
				.map(log -> new XpOverviewDTO.XpEvent(log.getSourceType(), log.getAmount(), log.getCreatedAt()))
				.toList());
	}

	/** Tính tỷ lệ XP đã đạt giữa ngưỡng cấp hiện tại và cấp kế tiếp. Cấp cuối trả tiến độ bằng 1. */
	static XpOverviewDTO.LevelInfo levelInfo(Level current, Level next, long exp) {
		long min = current.getRequiredExp();
		String title = LocalizedText.pick(current.getTitle(), current.getTitleEn());
		if (next == null) {
			return new XpOverviewDTO.LevelInfo(current.getLevelNumber(), title, min, null, 1);
		}
		double progress = (double) (exp - min) / (next.getRequiredExp() - min);
		return new XpOverviewDTO.LevelInfo(current.getLevelNumber(), title, min, next.getRequiredExp(),
				progress);
	}

	/**
	 * Cộng XP một lần cho mỗi {@code eventKey}. Request gửi lại nhận bản ghi cũ, gồm cả XP thưởng.
	 * Nếu nguồn XP hỗ trợ và booster còn hạn theo đồng hồ server, tính {@code bonus = base × (multiplier − 1)}.
	 * {@code users.exp} tăng theo tổng XP. XP tuần và bảng xếp hạng cũng tính phần thưởng thêm.
	 *
	 * @param userId người nhận XP.
	 * @param source nguồn XP, quyết định có thể áp dụng booster hay không.
	 * @param baseAmount số XP cơ bản trước khi áp dụng booster.
	 * @param eventKey khóa nhận diện duy nhất của lần cộng XP.
	 * @return bản ghi XP đã cấp hoặc bản ghi của lần xử lý trước.
	 */
	@Transactional
	public ExperienceLog award(Long userId, XpSourceType source, int baseAmount, String eventKey) {
		if (baseAmount <= 0 || source == null || eventKey == null || eventKey.isBlank()) {
			throw new IllegalArgumentException("positive baseAmount, source and eventKey are required");
		}
		User user = Economy.lockUser(userRepository, userId);
		ExperienceLog existing = experienceLogRepository.findByEventKey(eventKey).orElse(null);
		if (existing != null) {
			return existing;
		}
		Instant now = Economy.now();
		// Chỉ tra booster còn hạn nếu loại hoạt động này cho phép nhân XP.
		BoosterActivation booster = source.isBoostable()
				? activationRepository.findFirstByUserIdAndExpiresAtAfterOrderByExpiresAtDesc(userId, now).orElse(null)
				: null;
		// Ví dụ lượt ôn có 2 XP cơ bản, booster hệ số 2 cộng thêm 2, nên bản ghi amount là 4 XP.
		int bonus = booster == null ? 0 : baseAmount * (ShopItemType.XP_BOOSTER_MULTIPLIER - 1);
		// Lưu riêng XP cơ bản, phần cộng thêm và tổng để màn hình lịch sử giải thích được số XP đã nhận.
		ExperienceLog log = experienceLogRepository.save(ExperienceLog.builder()
				.id(UUID.randomUUID().toString())
				.user(user)
				.baseAmount(baseAmount)
				.bonusAmount(bonus)
				.amount(baseAmount + bonus)
				.boosterActivationId(booster == null ? null : booster.getId())
				.sourceType(source)
				.eventKey(eventKey)
				.createdAt(now)
				.build());
		// So XP trước và sau khi cộng để tìm các mốc lên cấp vừa vượt qua trong cùng transaction.
		long before = user.getExp();
		user.setExp(before + log.getAmount());
		levelUpService.onExpGained(user, before, user.getExp());
		return log;
	}
}
