package vn.ptit.snapvocab.pronunciation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import vn.ptit.snapvocab.mission.service.MissionTracker;
import vn.ptit.snapvocab.progress.service.ProgressService;
import vn.ptit.snapvocab.pronunciation.config.AzureSpeechProperties;
import vn.ptit.snapvocab.pronunciation.service.AzureSpeechClient.AzureAssessmentResult;
import vn.ptit.snapvocab.support.LocalMySqlJpaTest;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.xp.service.XpService;

@LocalMySqlJpaTest
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=update")
@Import({PronunciationService.class, AzureSpeechProperties.class})
class PronunciationAssessmentIntegrationTest {

	@Autowired private PronunciationService service;
	@Autowired private UserRepository users;
	@Autowired private JdbcTemplate jdbc;
	@MockitoBean private CacheManager cache;
	@MockitoBean private AzureSpeechClient speech;
	@MockitoBean private XpService xp;
	@MockitoBean private ProgressService progress;
	@MockitoBean private MissionTracker missions;

	private Long userId;

	@AfterEach
	void removeFixtures() {
		if (userId != null) {
			jdbc.update("DELETE FROM user_pronunciation_attempts WHERE user_id = ?", userId);
			users.deleteById(userId);
		}
	}

	@Test
	void unrecognizedAudioIsStoredForTheLearnerWithoutAwardingXp() {
		userId = users.save(User.builder().email("pron-it-" + UUID.randomUUID() + "@example.test")
				.password(new BCryptPasswordEncoder(4).encode("test-password"))
				.firstName("Speech").lastName("Tester").activated(true).build()).getId();
		var audio = new MockMultipartFile("audio", "sample.wav", "audio/wav", new byte[]{1});
		when(speech.assess(audio, "apple")).thenReturn(new AzureAssessmentResult("NoMatch", "", "apple",
				0, 0, 0, 0, "None", null, List.of(), List.of(), null, null));

		var result = service.assess(userId, audio, " apple ", null, null);

		assertThat(result.recognitionStatus()).isEqualTo("NoMatch");
		assertThat(result.xpAwarded()).isZero();
		assertThat(jdbc.queryForObject("SELECT xp_awarded FROM user_pronunciation_attempts"
				+ " WHERE user_id = ? AND reference_text = 'apple'", Integer.class, userId)).isZero();
		verifyNoInteractions(xp, progress);
	}
}
