package vn.ptit.snapvocab.xp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import vn.ptit.snapvocab.common.exception.BadRequestAlertException;
import vn.ptit.snapvocab.notification.domain.Notification;
import vn.ptit.snapvocab.notification.domain.UserNotification;
import vn.ptit.snapvocab.notification.domain.enumeration.NotificationType;
import vn.ptit.snapvocab.notification.repository.NotificationRepository;
import vn.ptit.snapvocab.notification.repository.UserNotificationRepository;
import vn.ptit.snapvocab.shop.domain.CoinTransaction;
import vn.ptit.snapvocab.shop.domain.ShopItem;
import vn.ptit.snapvocab.shop.domain.enumeration.CoinSourceType;
import vn.ptit.snapvocab.shop.repository.CoinTransactionRepository;
import vn.ptit.snapvocab.shop.repository.ShopItemRepository;
import vn.ptit.snapvocab.shop.service.ShopMapper;
import vn.ptit.snapvocab.shop.service.ShopRewardService;
import vn.ptit.snapvocab.shop.service.WalletService;
import vn.ptit.snapvocab.user.domain.Level;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.LevelRepository;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.xp.domain.UserLevelUp;
import vn.ptit.snapvocab.xp.repository.UserLevelUpRepository;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class LevelUpServiceTest {

	@Mock private LevelRepository levelRepository;
	@Mock private UserLevelUpRepository userLevelUpRepository;
	@Mock private UserRepository userRepository;
	@Mock private CoinTransactionRepository coinTransactionRepository;
	@Mock private ShopItemRepository shopItemRepository;
	@Mock private WalletService walletService;
	@Mock private ShopRewardService shopRewardService;
	@Mock private ShopMapper shopMapper;
	@Mock private NotificationRepository notificationRepository;
	@Mock private UserNotificationRepository userNotificationRepository;
	@InjectMocks private LevelUpService service;

	private final List<Level> catalog = LevelCatalog.defaults();
	private User user;

	@BeforeEach
	void setUp() {
		user = User.builder().id(7L).password("x").exp(0L).coin(0L).build();
		when(levelRepository.findAllByOrderByLevelNumberAsc()).thenReturn(catalog);
		when(levelRepository.findByRequiredExpGreaterThanAndRequiredExpLessThanEqualOrderByLevelNumberAsc(anyLong(),
				anyLong())).thenAnswer(inv -> {
					long before = inv.getArgument(0);
					long after = inv.getArgument(1);
					return catalog.stream().filter(l -> l.getRequiredExp() > before && l.getRequiredExp() <= after)
							.toList();
				});
		when(coinTransactionRepository.findByEventKey(anyString())).thenReturn(Optional.empty());
		when(userLevelUpRepository.save(any(UserLevelUp.class))).thenAnswer(inv -> inv.getArgument(0));
		when(notificationRepository.saveAndFlush(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));
	}

	@Test
	void awardThatCrossesNoLevelQueriesNothingAndPaysNothing() {
		service.onExpGained(user, 10, 40);

		verify(levelRepository, never())
				.findByRequiredExpGreaterThanAndRequiredExpLessThanEqualOrderByLevelNumberAsc(anyLong(), anyLong());
		verify(walletService, never()).apply(any(), anyLong(), any(), any(), any(), any(), any());
		verify(userLevelUpRepository, never()).save(any());
	}

	@Test
	void reachingLevelTwoPaysItsCoinOnceAndNotifies() {
		service.onExpGained(user, 40, 52);

		verify(walletService).apply(user, 30, CoinSourceType.LEVEL_REWARD, "LEVEL_2", "Lên cấp 2", "Level 2 reward",
				"LEVEL_REWARD:7:2");
		ArgumentCaptor<UserLevelUp> saved = ArgumentCaptor.forClass(UserLevelUp.class);
		verify(userLevelUpRepository).save(saved.capture());
		assertThat(saved.getValue().getLevelNumber()).isEqualTo(2);
		assertThat(saved.getValue().getTitle()).isEqualTo("Tân binh");
		assertThat(saved.getValue().getRewardCoin()).isEqualTo(30);
		assertThat(saved.getValue().getRewardItemCode()).isNull();
		ArgumentCaptor<Notification> notification = ArgumentCaptor.forClass(Notification.class);
		verify(notificationRepository).saveAndFlush(notification.capture());
		assertThat(notification.getValue().getRoute()).isEqualTo("/level-progress");
		assertThat(notification.getValue().getDedupeKey()).isEqualTo("LEVEL_UP:7:2");
		assertThat(notification.getValue().getType()).isEqualTo(NotificationType.LEVEL_UP);
		verify(userNotificationRepository).save(any(UserNotification.class));
	}

	@Test
	void aBigAwardPaysEveryLevelItCrossedButNotifiesOnlyTheHighest() {
		service.onExpGained(user, 0, 200); // levels 2 (50) and 3 (130)

		verify(walletService).apply(any(), eq(30L), any(), any(), any(), any(), eq("LEVEL_REWARD:7:2"));
		verify(walletService).apply(any(), eq(35L), any(), any(), any(), any(), eq("LEVEL_REWARD:7:3"));
		verify(userLevelUpRepository, times(2)).save(any());
		ArgumentCaptor<Notification> notification = ArgumentCaptor.forClass(Notification.class);
		verify(notificationRepository).saveAndFlush(notification.capture());
		assertThat(notification.getValue().getDedupeKey()).isEqualTo("LEVEL_UP:7:3");
	}

	@Test
	void aLevelAlreadyRecordedIsNeverPaidAgain() {
		when(userLevelUpRepository.existsByUserIdAndLevelNumber(7L, 2)).thenReturn(true);

		service.onExpGained(user, 40, 60);

		verify(walletService, never()).apply(any(), anyLong(), any(), any(), any(), any(), any());
		verify(userLevelUpRepository, never()).save(any());
		verify(notificationRepository, never()).saveAndFlush(any());
	}

	@Test
	void coinAlreadyOnTheLedgerIsNotPaidTwice() {
		when(coinTransactionRepository.findByEventKey("LEVEL_REWARD:7:2"))
				.thenReturn(Optional.of(new CoinTransaction()));

		service.onExpGained(user, 40, 60);

		verify(walletService, never()).apply(any(), anyLong(), any(), any(), any(), any(), any());
		verify(userLevelUpRepository).save(any());
	}

	@Test
	void milestoneGrantsItsItemWithTheCoinFallback() {
		when(shopItemRepository.findByCode("FRAME_BRONZE_LEARNER")).thenReturn(Optional.of(new ShopItem()));
		when(shopRewardService.grantShopItemReward(7L, "FRAME_BRONZE_LEARNER", 1, 175, CoinSourceType.LEVEL_REWARD,
				"LEVEL_REWARD:7:10:ITEM")).thenReturn(new ShopRewardService.RewardGrant(0, 175));
		long level10 = LevelCatalog.requiredExp(10);

		service.onExpGained(user, level10 - 1, level10);

		ArgumentCaptor<UserLevelUp> saved = ArgumentCaptor.forClass(UserLevelUp.class);
		verify(userLevelUpRepository).save(saved.capture());
		assertThat(saved.getValue().getRewardItemCode()).isEqualTo("FRAME_BRONZE_LEARNER");
		assertThat(saved.getValue().getRewardItemGranted()).isZero();
		assertThat(saved.getValue().getRewardFallbackCoin()).isEqualTo(175);
		verify(walletService).apply(user, 70, CoinSourceType.LEVEL_REWARD, "LEVEL_10", "Lên cấp 10", "Level 10 reward",
				"LEVEL_REWARD:7:10");
	}

	@Test
	void aRewardItemMissingFromTheShopIsSkippedInsteadOfFailingTheAward() {
		when(shopItemRepository.findByCode(anyString())).thenReturn(Optional.empty());
		long level5 = LevelCatalog.requiredExp(5);

		service.onExpGained(user, level5 - 1, level5);

		verify(shopRewardService, never()).grantShopItemReward(anyLong(), anyString(), anyInt(), anyLong(), any(),
				anyString());
		ArgumentCaptor<UserLevelUp> saved = ArgumentCaptor.forClass(UserLevelUp.class);
		verify(userLevelUpRepository).save(saved.capture());
		assertThat(saved.getValue().getRewardItemCode()).isNull();
		assertThat(saved.getValue().getRewardCoin()).isEqualTo(45);
	}

	@Test
	void noLevelsConfiguredMeansNoLevelUps() {
		when(levelRepository.findAllByOrderByLevelNumberAsc()).thenReturn(Collections.emptyList());

		service.onExpGained(user, 0, 100_000);

		verify(userLevelUpRepository, never()).save(any());
	}

	@Test
	void pendingListsALevelWithoutAnItem() {
		UserLevelUp plain = UserLevelUp.builder().id(4L).user(user).levelNumber(11).title("Thợ săn từ vựng")
				.rewardCoin(75).rewardItemCode(null).rewardItemGranted(0).rewardFallbackCoin(0L).build();
		when(userLevelUpRepository.findByUserIdAndSeenAtIsNullOrderByLevelNumberAsc(7L)).thenReturn(List.of(plain));

		assertThat(service.pending(7L)).singleElement().satisfies(l -> {
			assertThat(l.levelNumber()).isEqualTo(11);
			assertThat(l.rewardItem()).isNull();
		});
		verify(shopItemRepository, never()).findByCodeIn(any());
	}

	@Test
	void markSeenRejectsEmptyOrOversizedIdLists() {
		assertThatThrownBy(() -> service.markSeen(7L, List.of())).isInstanceOf(BadRequestAlertException.class);
		List<Long> tooMany = IntStream.rangeClosed(1, 51).mapToObj(Long::valueOf).toList();
		assertThatThrownBy(() -> service.markSeen(7L, tooMany)).isInstanceOf(BadRequestAlertException.class);
	}

	@Test
	void markSeenReturnsWhatIsLeft() {
		when(userLevelUpRepository.countByUserIdAndSeenAtIsNull(7L)).thenReturn(1L);

		assertThat(service.markSeen(7L, List.of(3L, 3L)).unseenCount()).isEqualTo(1);
		verify(userLevelUpRepository).markSeen(eq(7L), eq(java.util.Set.of(3L)), any());
	}
}
