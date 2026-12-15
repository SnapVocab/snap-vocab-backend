package vn.ptit.snapvocab.progress.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.ptit.snapvocab.progress.domain.StreakFreezeDay;
import vn.ptit.snapvocab.progress.repository.StreakFreezeDayRepository;
import vn.ptit.snapvocab.shop.domain.UserItem;
import vn.ptit.snapvocab.shop.domain.enumeration.ShopItemType;
import vn.ptit.snapvocab.shop.repository.UserItemRepository;
import vn.ptit.snapvocab.shop.service.Economy;
import vn.ptit.snapvocab.user.domain.User;

/**
 * Dùng một lượt giữ streak cho mỗi ngày bỏ học, từ ngày cũ nhất. Nếu hết lượt giữa chừng thì chốt chuỗi đã đứt về 0.
 * Lượt mua sau đó không giữ lại ngày trong chuỗi đã đứt.
 * Luồng ghi quyết toán dưới khóa user trước khi đổi số lượt. Luồng đọc tính cùng quy tắc để hiển thị mà không cần cron.
 */
@Service
@RequiredArgsConstructor
public class StreakFreezeService {

	private final UserItemRepository userItemRepository;
	private final StreakFreezeDayRepository dayRepository;

	/**
	 * {@code coveredThrough} là ngày cuối chuỗi phủ tới, gồm cả ngày được giữ. Null nếu user chưa từng học.
	 * {@code remaining} là số lượt còn. {@code lastFrozen} là ngày gần nhất đã dùng lượt, tính cả lần quyết toán này.
	 */
	public record Settlement(int consumed, boolean broken, LocalDate coveredThrough, int remaining,
			LocalDate lastFrozen) {

		/** Hiển thị streak đã lưu nếu chuỗi phủ đến hôm qua, nếu không trả 0. */
		public int streak(int stored, LocalDate today) {
			return stored > 0 && !broken && coveredThrough != null && !coveredThrough.isBefore(today.minusDays(1))
					? stored : 0;
		}

		/** Trả 0 khi user mới hoặc chuỗi đã đứt. Trả độ dài chuỗi khi vẫn còn hiệu lực. */
		public int shownStreak(int stored, LocalDate today) {
			return streak(stored, today);
		}
	}

	/** Lấy ngày học hiện tại cho các luồng ghi ngoài hoạt động học, ví dụ mua hoặc nhận thưởng. */
	public static LocalDate today() {
		return LocalDate.ofInstant(Economy.now(), ProgressService.ZONE);
	}

	/** Tính các ngày thiếu trước hôm nay. Ví dụ học lần cuối thứ Hai và hôm nay thứ Năm thì thiếu thứ Ba và thứ Tư. */
	static Settlement settle(int stored, LocalDate lastStudied, LocalDate lastFrozen, int held, LocalDate today) {
		LocalDate covered = lastFrozen != null && (lastStudied == null || lastFrozen.isAfter(lastStudied))
				? lastFrozen : lastStudied;
		long missed = covered == null ? 0 : ChronoUnit.DAYS.between(covered, today) - 1;
		if (stored <= 0 || lastStudied == null || missed <= 0) {
			return new Settlement(0, false, covered, held, lastFrozen);
		}
		// Nếu thiếu hai ngày và chỉ có một lượt, dùng cho ngày cũ hơn. Chuỗi vẫn đứt vì còn một ngày thiếu.
		int consumed = (int) Math.min(missed, held);
		LocalDate reached = covered.plusDays(consumed);
		return new Settlement(consumed, consumed < missed, reached, held - consumed, consumed > 0 ? reached : lastFrozen);
	}

	/** Tính và ghi số lượt giữ streak đã dùng. Caller giữ khóa user. Trừ từ item vào danh mục sớm nhất trước. */
	@Transactional(propagation = Propagation.MANDATORY)
	public Settlement settle(User user, LocalDate today) {
		List<UserItem> units = userItemRepository.findAllByUserIdAndType(user.getId(), ShopItemType.STREAK_FREEZE);
		Settlement s = evaluate(user, units, today);
		if (s.consumed() > 0) {
			Iterator<UserItem> source = units.iterator();
			UserItem unit = source.next();
			List<StreakFreezeDay> days = new ArrayList<>();
			for (LocalDate day = s.coveredThrough().minusDays(s.consumed() - 1L); !day.isAfter(s.coveredThrough());
					day = day.plusDays(1)) {
				while (unit.getQuantity() == 0) {
					unit = source.next();
				}
				unit.setQuantity(unit.getQuantity() - 1);
				days.add(StreakFreezeDay.builder().user(user).frozenDate(day).shopItem(unit.getItem()).build());
			}
			dayRepository.saveAll(days);
			userItemRepository.saveAllAndFlush(units);
		}
		if (s.broken()) {
			user.setStreakDays(0);
		}
		return s;
	}

	/** Tính trước kết quả để hiển thị streak mà chưa cập nhật số lượt. */
	public Settlement preview(User user, LocalDate today) {
		return evaluate(user, userItemRepository.findAllByUserIdAndType(user.getId(), ShopItemType.STREAK_FREEZE),
				today);
	}

	/**
	 * Tính số lượt còn lại theo mã item sau phần quyết toán đang chờ cho màn hình Shop và kho đồ.
	 * {@code owned} là các item user sở hữu. Trả map rỗng nếu không có lượt giữ streak.
	 */
	public Map<Long, Integer> unitsLeft(User user, List<UserItem> owned, LocalDate today) {
		List<UserItem> units = owned.stream().filter(ui -> ui.getItemType() == ShopItemType.STREAK_FREEZE)
				.sorted(Comparator.comparing(ui -> ui.getItem().getId())).toList();
		if (units.isEmpty()) {
			return Map.of();
		}
		int consumed = evaluate(user, units, today).consumed();
		Map<Long, Integer> left = new HashMap<>();
		for (UserItem unit : units) {
			int taken = Math.min(consumed, unit.getQuantity());
			consumed -= taken;
			left.put(unit.getItem().getId(), unit.getQuantity() - taken);
		}
		return left;
	}

	private Settlement evaluate(User user, List<UserItem> units, LocalDate today) {
		LocalDate lastStudied = user.getLastStudiedAt() == null ? null
				: LocalDate.ofInstant(user.getLastStudiedAt(), ProgressService.ZONE);
		return settle(user.getStreakDays(), lastStudied, dayRepository.findLastFrozenDate(user.getId()),
				units.stream().mapToInt(UserItem::getQuantity).sum(), today);
	}
}
