package vn.ptit.snapvocab.pronunciation.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.ptit.snapvocab.pronunciation.domain.PronunciationLesson;
import vn.ptit.snapvocab.pronunciation.domain.PronunciationLessonItem;
import vn.ptit.snapvocab.pronunciation.domain.PronunciationUnit;
import vn.ptit.snapvocab.pronunciation.repository.PronunciationLessonItemRepository;
import vn.ptit.snapvocab.pronunciation.repository.PronunciationLessonRepository;
import vn.ptit.snapvocab.pronunciation.repository.PronunciationUnitRepository;

/**
 * Seeds the 7-unit / 36-lesson international IPA pronunciation curriculum from
 * {@code classpath:pronunciation-curriculum.json} idempotently by {@code code}.
 */
@Component
@RequiredArgsConstructor
public class PronunciationCurriculumSeeder implements ApplicationRunner {

	private static final Logger LOG = LoggerFactory.getLogger(PronunciationCurriculumSeeder.class);

	private final PronunciationUnitRepository unitRepository;
	private final PronunciationLessonRepository lessonRepository;
	private final PronunciationLessonItemRepository itemRepository;
	private final ObjectMapper objectMapper;
	private final PlatformTransactionManager transactionManager;

	@Override
	public void run(ApplicationArguments args) {
		ClassPathResource resource = new ClassPathResource("pronunciation-curriculum.json");
		if (!resource.exists()) {
			LOG.warn("pronunciation-curriculum.json not found on classpath; skipping pronunciation seed.");
			return;
		}
		SeedRoot root;
		try (InputStream is = resource.getInputStream()) {
			root = objectMapper.readValue(is, SeedRoot.class);
		} catch (IOException ex) {
			throw new IllegalStateException("Failed to read pronunciation-curriculum.json", ex);
		}
		if (root.units() == null || root.units().isEmpty()) {
			return;
		}
		TransactionTemplate tx = new TransactionTemplate(transactionManager);
		tx.executeWithoutResult(status -> seedUnits(root.units()));
	}

	private void seedUnits(List<SeedUnit> units) {
		int unitsInserted = 0;
		int lessonsInserted = 0;
		int itemsInserted = 0;

		for (SeedUnit su : units) {
			PronunciationUnit existingUnit = unitRepository.findByCode(su.code()).orElse(null);
			PronunciationUnit unit;
			if (existingUnit == null) {
				unit = unitRepository.save(PronunciationUnit.builder()
						.code(su.code())
						.title(su.title())
						.description(su.description())
						.sortOrder(su.sortOrder())
						.build());
				unitsInserted++;
			} else {
				unit = existingUnit;
			}

			if (su.lessons() == null) {
				continue;
			}
			for (SeedLesson sl : su.lessons()) {
				PronunciationLesson existingLesson = lessonRepository.findByCode(sl.code()).orElse(null);
				PronunciationLesson lesson;
				if (existingLesson == null) {
					lesson = lessonRepository.save(PronunciationLesson.builder()
							.unit(unit)
							.code(sl.code())
							.title(sl.title())
							.targetPhonemesJson(serializePhonemes(sl.targetPhonemes()))
							.tipVi(sl.tipVi())
							.sortOrder(sl.sortOrder())
							.build());
					lessonsInserted++;
				} else {
					lesson = existingLesson;
				}

				if (sl.items() == null || sl.items().isEmpty()) {
					continue;
				}
				List<PronunciationLessonItem> existingItems =
						itemRepository.findByLessonIdOrderBySortOrderAscIdAsc(lesson.getId());
				if (existingItems.isEmpty()) {
					for (SeedItem si : sl.items()) {
						itemRepository.save(PronunciationLessonItem.builder()
								.lesson(lesson)
								.text(si.text())
								.ipa(si.ipa())
								.meaningVi(si.meaningVi())
								.itemType(si.itemType())
								.wordId(si.wordId())
								.sortOrder(si.sortOrder())
								.build());
						itemsInserted++;
					}
				}
			}
		}

		if (unitsInserted > 0 || lessonsInserted > 0 || itemsInserted > 0) {
			LOG.info("Pronunciation curriculum seeded: {} units, {} lessons, {} items.",
					unitsInserted, lessonsInserted, itemsInserted);
		}
	}

	private String serializePhonemes(List<String> targetPhonemes) {
		try {
			return objectMapper.writeValueAsString(targetPhonemes == null ? List.of() : targetPhonemes);
		} catch (IOException ex) {
			throw new IllegalStateException("Failed to serialize targetPhonemes", ex);
		}
	}

	private record SeedRoot(Integer version, List<SeedUnit> units) {}

	private record SeedUnit(
			String code,
			String title,
			String description,
			Integer sortOrder,
			List<SeedLesson> lessons
	) {}

	private record SeedLesson(
			String code,
			String title,
			List<String> targetPhonemes,
			String tipVi,
			Integer sortOrder,
			List<SeedItem> items
	) {}

	private record SeedItem(
			String text,
			String ipa,
			String meaningVi,
			String itemType,
			Long wordId,
			Integer sortOrder
	) {}
}

