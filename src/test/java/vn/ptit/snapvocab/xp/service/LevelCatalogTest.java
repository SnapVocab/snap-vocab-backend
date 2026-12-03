package vn.ptit.snapvocab.xp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Test;
import vn.ptit.snapvocab.user.domain.Level;
import vn.ptit.snapvocab.user.repository.LevelRepository;

class LevelCatalogTest {

	@Test
	void curveMatchesTheAgreedMilestones() {
		assertThat(LevelCatalog.requiredExp(1)).isZero();
		assertThat(LevelCatalog.requiredExp(2)).isEqualTo(50);
		assertThat(LevelCatalog.requiredExp(5)).isEqualTo(380);
		assertThat(LevelCatalog.requiredExp(10)).isEqualTo(1530);
		assertThat(LevelCatalog.requiredExp(20)).isEqualTo(6080);
		assertThat(LevelCatalog.requiredExp(50)).isEqualTo(37730);
	}

	@Test
	void eachLevelCostsThirtyMoreThanTheLast() {
		for (int k = 2; k <= LevelCatalog.MAX_LEVEL; k++) {
			assertThat(LevelCatalog.requiredExp(k) - LevelCatalog.requiredExp(k - 1)).isEqualTo(50 + 30L * (k - 2));
		}
	}

	@Test
	void defaultsCoverFiftyLevelsWithTitlesRewardsAndMilestoneItems() {
		List<Level> levels = LevelCatalog.defaults();
		assertThat(levels).hasSize(50);
		assertThat(levels.get(0).getRewardCoin()).isZero();
		assertThat(levels.get(1).getRewardCoin()).isEqualTo(30);
		assertThat(levels.get(49).getRewardCoin()).isEqualTo(270);
		assertThat(levels.get(4).getTitle()).isEqualTo("Người học chăm");
		assertThat(levels.get(49).getTitle()).isEqualTo("Huyền thoại");
		assertThat(levels.get(4).getRewardItemCode()).isEqualTo("STREAK_FREEZE");
		assertThat(levels.get(9).getRewardItemCode()).isEqualTo("FRAME_BRONZE_LEARNER");
		assertThat(levels.get(49).getRewardItemCode()).isEqualTo("FRAME_LEGENDARY");
		assertThat(levels.stream().filter(l -> l.getRewardItemCode() != null)).hasSize(7);
	}

	@Test
	void seederFillsOnlyAnEmptyTable() {
		LevelRepository repository = mock(LevelRepository.class);
		LevelCatalogSeeder seeder = new LevelCatalogSeeder(repository, true);

		when(repository.count()).thenReturn(3L);
		seeder.seed(LevelCatalog.defaults());
		verify(repository, never()).saveAll(anyList());

		when(repository.count()).thenReturn(0L);
		seeder.seed(LevelCatalog.defaults());
		verify(repository).saveAll(anyList());
	}
}
