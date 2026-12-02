package vn.ptit.snapvocab.xp.service;

import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import vn.ptit.snapvocab.user.domain.Level;
import vn.ptit.snapvocab.user.repository.LevelRepository;

/**
 * Fills the levels table with {@link LevelCatalog#defaults()} when it is empty. A table that already has rows is
 * left alone, so thresholds, titles and rewards edited in SQL survive restarts.
 */
@Slf4j
@Component
public class LevelCatalogSeeder implements ApplicationRunner {

	private final LevelRepository levelRepository;
	private final boolean enabled;

	public LevelCatalogSeeder(LevelRepository levelRepository,
			@Value("${snapvocab.levels.seed-on-startup:true}") boolean enabled) {
		this.levelRepository = levelRepository;
		this.enabled = enabled;
	}

	@Override
	public void run(ApplicationArguments args) {
		if (enabled) {
			seed(LevelCatalog.defaults());
		}
	}

	void seed(List<Level> catalog) {
		if (levelRepository.count() > 0) {
			return;
		}
		try {
			levelRepository.saveAll(catalog);
			log.info("Seeded {} levels", catalog.size());
		} catch (DataIntegrityViolationException e) {
			// Another instance seeded the table at the same moment: its rows are the same defaults.
			log.info("Levels already seeded by another instance");
		}
	}
}
