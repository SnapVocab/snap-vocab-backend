package vn.ptit.snapvocab.pronunciation.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.CacheManager;
import vn.ptit.snapvocab.common.exception.BadRequestAlertException;
import vn.ptit.snapvocab.mission.service.MissionTracker;
import vn.ptit.snapvocab.progress.service.ProgressService;
import vn.ptit.snapvocab.pronunciation.config.AzureSpeechProperties;
import vn.ptit.snapvocab.pronunciation.repository.PronunciationLessonItemRepository;
import vn.ptit.snapvocab.pronunciation.repository.PronunciationLessonRepository;
import vn.ptit.snapvocab.pronunciation.repository.PronunciationUnitRepository;
import vn.ptit.snapvocab.pronunciation.repository.UserPronunciationAttemptRepository;
import vn.ptit.snapvocab.pronunciation.repository.UserPronunciationPhonemeStatRepository;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.xp.service.XpService;

@ExtendWith(MockitoExtension.class)
class PronunciationServiceTest {

	@Mock private CacheManager cache;
	@Mock private PronunciationUnitRepository units;
	@Mock private PronunciationLessonRepository lessons;
	@Mock private PronunciationLessonItemRepository items;
	@Mock private UserPronunciationAttemptRepository attempts;
	@Mock private UserPronunciationPhonemeStatRepository phonemes;
	@Mock private UserRepository users;
	@Mock private AzureSpeechClient speech;
	@Mock private XpService xp;
	@Mock private ProgressService progress;
	@Mock private MissionTracker missions;

	private PronunciationService service;
	private AzureSpeechProperties settings;

	@BeforeEach
	void setUp() {
		settings = new AzureSpeechProperties();
		service = new PronunciationService(cache, units, lessons, items, attempts, phonemes, users, settings,
				speech, xp, progress, missions, new ObjectMapper());
	}

	@Test
	void blankReferenceIsRejectedBeforeCallingSpeechRecognition() {
		assertThatThrownBy(() -> service.assess(7L, null, "  ", null, null))
				.isInstanceOf(BadRequestAlertException.class).hasMessageContaining("referenceText");
		verifyNoInteractions(attempts, speech, xp);
	}

	@Test
	void dailyLimitIsCheckedBeforeCallingSpeechRecognition() {
		settings.setQuotaPerDay(2);
		when(attempts.findPracticedTextsToday(eq(7L), any(), any())).thenReturn(List.of("apple", "bread"));

		assertThatThrownBy(() -> service.assess(7L, null, "water", null, null))
				.isInstanceOf(BadRequestAlertException.class).hasMessageContaining("quota reached");
		verifyNoInteractions(speech, xp);
	}
}
