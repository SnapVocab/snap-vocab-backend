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
 * Dùng cấu hình mặc định khi bảng cấp trống. Giữ các mốc, tên và thưởng đã lưu khi khởi động lần sau.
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
			// Instance khác đã thêm cùng bộ cấp mặc định trong lúc chờ.
			log.info("Levels already seeded by another instance");
		}
	}
}
