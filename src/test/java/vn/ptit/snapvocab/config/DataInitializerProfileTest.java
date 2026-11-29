package vn.ptit.snapvocab.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.ptit.snapvocab.support.LocalMySqlJpaTest;
import vn.ptit.snapvocab.user.repository.AuthorityRepository;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.vocab.config.SemanticBindingMigration;
import vn.ptit.snapvocab.vocab.repository.SchemaRepository;

/** WI-01 (S-01): the shared admin@snapvocab.com / "admin" account is seeded on the dev profile only. */
@LocalMySqlJpaTest
@Import({ SemanticBindingMigration.class, DataInitializerProfileTest.Beans.class })
class DataInitializerProfileTest {

	private static final String ADMIN_EMAIL = "admin@snapvocab.com";

	@TestConfiguration
	static class Beans {
		@Bean
		PasswordEncoder passwordEncoder() {
			return new BCryptPasswordEncoder(4);
		}
	}

	@Autowired
	private AuthorityRepository authorityRepository;
	@Autowired
	private UserRepository userRepository;
	@Autowired
	private PasswordEncoder passwordEncoder;
	@Autowired
	private SchemaRepository schemaRepository;
	@Autowired
	private SemanticBindingMigration semanticBindingMigration;
	@Autowired
	private JdbcTemplate jdbcTemplate;
	@Autowired
	private PlatformTransactionManager transactionManager;

	@BeforeEach
	void removeSharedAdmin() {
		jdbcTemplate.update("DELETE FROM user_authorities WHERE user_id IN (SELECT id FROM users WHERE email = ?)", ADMIN_EMAIL);
		jdbcTemplate.update("DELETE FROM users WHERE email = ?", ADMIN_EMAIL);
	}

	@ParameterizedTest
	@ValueSource(strings = { "prod", "staging", "test" })
	void nonDevProfilesSeedNoAdmin(String profile) {
		run(profile);

		assertThat(userRepository.findOneByEmailIgnoreCase(ADMIN_EMAIL)).isEmpty();
		assertThat(authorityRepository.existsById("ROLE_ADMIN")).isTrue();
		assertThat(schemaRepository.findByCode("DEFAULT_ENGLISH")).isPresent();
	}

	@ParameterizedTest
	@ValueSource(strings = { "dev" })
	void devProfileSeedsTheSharedAdmin(String profile) {
		run(profile);

		var admin = userRepository.findOneByEmailIgnoreCase(ADMIN_EMAIL).orElseThrow();
		assertThat(passwordEncoder.matches("admin", admin.getPassword())).isTrue();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM user_authorities WHERE user_id = ? AND authority_name = 'ROLE_ADMIN'",
				Long.class, admin.getId())).isEqualTo(1L);
	}

	private void run(String profile) {
		MockEnvironment environment = new MockEnvironment();
		environment.setActiveProfiles(profile);
		DataInitializer initializer = new DataInitializer(authorityRepository, userRepository, passwordEncoder,
				schemaRepository, semanticBindingMigration, environment);
		new TransactionTemplate(transactionManager).executeWithoutResult(status -> initializer.run());
	}
}
