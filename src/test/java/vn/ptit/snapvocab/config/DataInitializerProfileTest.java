package vn.ptit.snapvocab.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import vn.ptit.snapvocab.vocab.domain.TemplateElement;
import vn.ptit.snapvocab.vocab.domain.enumeration.SemanticRole;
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
		jdbcTemplate.update("DELETE FROM collections WHERE owner_id IN (SELECT id FROM users WHERE email = ?)", ADMIN_EMAIL);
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

	@Test
	void upgradesLegacyExamplesOnceWithoutReplacingTheExistingAttributes() {
		run("test");
		var tx = new TransactionTemplate(transactionManager);
		Long exampleId = tx.execute(status -> {
			var schema = schemaRepository.findByCode("DEFAULT_ENGLISH").orElseThrow();
			var group = schema.getAttributeGroups().stream().filter(g -> g.getName().equals("examples")).findFirst().orElseThrow();
			var content = group.getAttributes().stream().filter(a -> a.getName().equals("content")).findFirst().orElseThrow();
			content.setRequired(true);
			var legacy = schema.getAttributeGroups().stream().filter(g -> g.getName().equals("meaning"))
					.flatMap(g -> g.getAttributes().stream()).filter(a -> a.getName().equals("meaning")).findFirst().orElseThrow();
			legacy.setRequired(true);
			for (var template : schema.getTemplates()) {
				template.getElements().removeIf(e -> e.getField() != null
						&& (e.getField().getSemanticRole() == SemanticRole.PART_OF_SPEECH
						|| e.getField().getSemanticRole() == SemanticRole.DEFINITION));
			}
			schemaRepository.flush();
			group.getAttributes().removeIf(a -> a.getName().equals("pos") || a.getName().equals("definition"));
			for (var template : schema.getTemplates()) {
				for (var element : template.getElements()) {
					var field = element.getField();
					if (field == null) continue;
					if (field.getSchemaAttribute().getGroup() == group && field.getSemanticRole() != SemanticRole.NATIVE_TRANSLATION) {
						element.setPosition(element.getPosition() - 2);
					} else if (field.getSchemaAttribute().getName().equals("definition")) {
						if ("STANDARD".equals(template.getCode())) {
							field.setSchemaAttribute(legacy);
							field.setHideIfEmpty(false);
						}
						field.setSemanticRole(SemanticRole.DEFINITION);
					}
				}
			}
			return content.getId();
		});
		run("test");
		run("test");
		tx.executeWithoutResult(status -> {
			var schema = schemaRepository.findByCode("DEFAULT_ENGLISH").orElseThrow();
			assertThat(schema.getTemplates()).hasSize(3);
			assertThat(schema.getAttributeGroups().stream().filter(g -> g.getName().equals("meaning"))
					.flatMap(g -> g.getAttributes().stream()).filter(a -> a.getName().equals("meaning")))
					.singleElement().satisfies(a -> assertThat(a.isRequired()).isFalse());
			for (var template : schema.getTemplates()) {
				var fields = template.getElements().stream().map(TemplateElement::getField)
						.filter(f -> f != null && f.getSemanticRole() != null).toList();
				assertThat(fields).filteredOn(f -> f.getSemanticRole() == SemanticRole.DEFINITION).hasSize(1);
				assertThat(fields).filteredOn(f -> f.getSemanticRole() != SemanticRole.NATIVE_TRANSLATION && f.getSchemaAttribute().getGroup().getName().equals("examples"))
						.extracting(f -> f.getSemanticRole()).containsExactly(SemanticRole.PART_OF_SPEECH,
								SemanticRole.DEFINITION, SemanticRole.EXAMPLE_SENTENCE);
				var example = fields.stream().filter(f -> f.getSemanticRole() == SemanticRole.EXAMPLE_SENTENCE)
						.findFirst().orElseThrow().getSchemaAttribute();
				assertThat(example.getId()).isEqualTo(exampleId);
				assertThat(example.isRequired()).isFalse();
			}
		});
	}

	private void run(String profile) {
		MockEnvironment environment = new MockEnvironment();
		environment.setActiveProfiles(profile);
		DataInitializer initializer = new DataInitializer(authorityRepository, userRepository, passwordEncoder,
				schemaRepository, semanticBindingMigration, environment, jdbcTemplate);
		new TransactionTemplate(transactionManager).executeWithoutResult(status -> initializer.run());
	}
}
