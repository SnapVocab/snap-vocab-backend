package vn.ptit.snapvocab.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.core.Ordered;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.mock.env.MockEnvironment;
import vn.ptit.snapvocab.SnapvocabApplication;

/** SEC-01: the backend refuses an unsafe environment before any bean, so before any datasource connection. */
class StartupSafetyCheckTest {

	// TEST-NET-1 (RFC 5737): never routable, so nothing real is reached even if a case went wrong.
	private static final String REMOTE = "jdbc:mariadb://192.0.2.10:3306/snapvocab";
	private static final String LOCAL = "jdbc:mariadb://localhost:3307/snapvocab";

	// ---- The real startup: real application*.yaml, real listener order, stopped right after the check. ----

	/** Thrown by a listener that runs after StartupSafetyCheck: reaching it means the check let the app through. */
	static class Passed extends RuntimeException {
	}

	private static Throwable start(String... args) {
		return start(Map.of(), args);
	}

	/**
	 * Hermetic: the JVM system properties and OS environment of the build are not visible (Jenkins runs the suite with
	 * -Dspring.profiles.active=test and SPRING_DATASOURCE_URL set); {@code env} stands in for the OS environment.
	 */
	private static Throwable start(Map<String, Object> env, String... args) {
		StandardEnvironment environment = new StandardEnvironment();
		MutablePropertySources sources = environment.getPropertySources();
		sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
		sources.replace(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, new SystemEnvironmentPropertySource(
				StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, env));
		SpringApplication app = new SpringApplication(SnapvocabApplication.class);
		app.setWebApplicationType(WebApplicationType.NONE);
		app.setEnvironment(environment);
		app.addListeners(new StopAfterCheck());
		try {
			app.run(args);
		} catch (Throwable t) {
			return t;
		}
		throw new AssertionError("the application context started");
	}

	static class StopAfterCheck implements ApplicationListener<ApplicationEnvironmentPreparedEvent>, Ordered {
		@Override
		public void onApplicationEvent(ApplicationEnvironmentPreparedEvent event) {
			throw new Passed();
		}

		@Override
		public int getOrder() {
			return Ordered.LOWEST_PRECEDENCE;
		}
	}

	@Test
	void noProfileIsRefusedBeforeTheContextExists() {
		Throwable t = start();
		assertThat(t).isInstanceOf(IllegalStateException.class).hasMessageContaining("SPRING_PROFILES_ACTIVE");
	}

	@Test
	void unknownOrSeveralProfilesAreRefused() {
		assertThat(start("--spring.profiles.active=production")).hasMessageContaining("SEC-01");
		assertThat(start("--spring.profiles.active=dev,prod")).hasMessageContaining("SEC-01");
		assertThat(start(Map.of("SPRING_PROFILES_ACTIVE", "dev,prod"))).hasMessageContaining("SEC-01");
	}

	@Test
	void devWithItsDefaultsIsLocalAndStarts() {
		assertThat(start("--spring.profiles.active=dev")).isInstanceOf(Passed.class);
	}

	@Test
	void devPointedAtTheRemoteDatabaseIsRefusedWithoutPrintingTheUrl() {
		Throwable t = start("--spring.profiles.active=dev", "--spring.datasource.url=" + REMOTE + "?password=s3cret");
		assertThat(t).hasMessageContaining("only connects to a local database").hasMessageContaining("192.0.2.10");
		assertThat(t.getMessage()).doesNotContain("s3cret").doesNotContain("password");
		assertThat(start(Map.of("SPRING_PROFILES_ACTIVE", "dev", "SPRING_DATASOURCE_URL", REMOTE)))
				.hasMessageContaining("only connects to a local database");
	}

	/** SEC-01-H2: Hikari connects to spring.datasource.hikari.jdbc-url when it is set, whatever spring.datasource.url says. */
	@Test
	void devCannotReachARemoteDatabaseThroughHikariSettings() {
		assertThat(start("--spring.profiles.active=dev", "--spring.datasource.hikari.jdbc-url=" + REMOTE))
				.hasMessageContaining("only connects to a local database").hasMessageContaining("192.0.2.10");
		assertThat(start(Map.of("SPRING_DATASOURCE_HIKARI_JDBCURL", REMOTE), "--spring.profiles.active=dev"))
				.hasMessageContaining("only connects to a local database");
		assertThat(start("--spring.profiles.active=dev", "--spring.datasource.hikari.jdbcUrl=" + REMOTE))
				.hasMessageContaining("only connects to a local database");
		// A DataSource class, JNDI or driver properties decide the target outside the URL: not verifiable, so refused.
		assertThat(start("--spring.profiles.active=dev",
				"--spring.datasource.hikari.data-source-class-name=org.mariadb.jdbc.MariaDbDataSource",
				"--spring.datasource.hikari.data-source-properties.url=" + REMOTE))
				.hasMessageContaining("only connects to a local database");
		assertThat(start("--spring.profiles.active=dev", "--spring.datasource.jndi-name=java:comp/env/jdbc/db"))
				.hasMessageContaining("only connects to a local database");
		assertThat(start("--spring.profiles.active=dev", "--spring.datasource.hikari.jdbc-url=" + LOCAL))
				.isInstanceOf(Passed.class);
	}

	@Test
	void stagingAndProdReachTheirRemoteDatabaseWithValidateOnly() {
		assertThat(start("--spring.profiles.active=staging", "--STAGING_DB_URL=" + REMOTE)).isInstanceOf(Passed.class);
		assertThat(start("--spring.profiles.active=prod", "--DB_URL=" + REMOTE)).isInstanceOf(Passed.class);
		assertThat(start("--spring.profiles.active=prod", "--DB_URL=" + REMOTE, "--spring.jpa.hibernate.ddl-auto=update"))
				.hasMessageContaining("would change the schema");
	}

	/** SEC-01-H2: every channel Spring Boot and Hibernate read for schema generation, checked on the merged result. */
	@Test
	void prodCannotWriteTheSchemaThroughAliases() {
		String[][] unsafe = {
				{ "--spring.jpa.properties.hibernate.hbm2ddl.auto=update" },
				// spring.jpa.properties beats spring.jpa.hibernate.ddl-auto in Boot's merge.
				{ "--spring.jpa.hibernate.ddl-auto=validate", "--spring.jpa.properties.hibernate.hbm2ddl.auto=create" },
				{ "--spring.jpa.hibernate.ddlAuto=update" },
				{ "--spring.jpa.properties.jakarta.persistence.schema-generation.database.action=create" },
				{ "--spring.jpa.properties.javax.persistence.schema-generation.database.action=drop-and-create" },
				// The vendor adapter's "update" only survives when Boot's own ddl-auto resolves to none.
				{ "--spring.jpa.hibernate.ddl-auto=none", "--spring.jpa.generate-ddl=true" },
				{ "--spring.sql.init.mode=always" },
				// Hibernate also reads each setting per contributor ("orm" for entities): <key>.<contributor>.
				{ "--spring.jpa.properties.hibernate.hbm2ddl.auto.orm=update" },
				{ "--spring.jpa.properties.jakarta.persistence.schema-generation.database.action.orm=create" } };
		for (String[] extra : unsafe) {
			String[] args = new String[extra.length + 2];
			args[0] = "--spring.profiles.active=prod";
			args[1] = "--DB_URL=" + REMOTE;
			System.arraycopy(extra, 0, args, 2, extra.length);
			assertThat(start(args)).as(String.join(" ", extra)).hasMessageContaining("would change the schema");
		}
		assertThat(start(Map.of("SPRING_JPA_PROPERTIES_HIBERNATE_HBM2DDL_AUTO", "update"), "--spring.profiles.active=prod",
				"--DB_URL=" + REMOTE)).hasMessageContaining("would change the schema");
		assertThat(start(Map.of("SPRING_JPA_HIBERNATE_DDL_AUTO", "create"), "--spring.profiles.active=prod",
				"--DB_URL=" + REMOTE)).hasMessageContaining("would change the schema");
		// Explicitly harmless values still start.
		assertThat(start("--spring.profiles.active=prod", "--DB_URL=" + REMOTE,
				"--spring.jpa.properties.hibernate.hbm2ddl.auto=none",
				"--spring.jpa.properties.jakarta.persistence.schema-generation.database.action=none",
				"--spring.sql.init.mode=never")).isInstanceOf(Passed.class);
		// prod's own ddl-auto: validate overrides the adapter's update.
		assertThat(start("--spring.profiles.active=prod", "--DB_URL=" + REMOTE, "--spring.jpa.generate-ddl=true"))
				.isInstanceOf(Passed.class);
	}

	// ---- The rules themselves. ----

	private static void check(String profile, String url, String ddl) {
		MockEnvironment env = new MockEnvironment();
		if (profile != null) {
			env.setActiveProfiles(profile.split(","));
		}
		if (url != null) {
			env.setProperty("spring.datasource.url", url);
		}
		if (ddl != null) {
			env.setProperty("spring.jpa.hibernate.ddl-auto", ddl);
		}
		new StartupSafetyCheck().postProcessEnvironment(env, null);
	}

	@Test
	void rules() {
		assertThatThrownBy(() -> check(null, LOCAL, "update")).hasMessageContaining("SPRING_PROFILES_ACTIVE");
		assertThatThrownBy(() -> check("default", LOCAL, "update")).hasMessageContaining("SPRING_PROFILES_ACTIVE");
		check("dev", LOCAL, "update");
		check("dev", "jdbc:mysql://127.0.0.1:3306/snapvocab", "update");
		check("test", "jdbc:mysql://127.0.0.1:3306/snapvocab_it", "create");
		assertThatThrownBy(() -> check("dev", REMOTE, "validate")).hasMessageContaining("only connects to a local database");
		assertThatThrownBy(() -> check("dev", null, "update")).hasMessageContaining("only connects to a local database");
		assertThatThrownBy(() -> check("test", REMOTE, "create")).hasMessageContaining("only connects to a local database");
		check("prod", REMOTE, "validate");
		check("prod", REMOTE, "none");
		check("staging", REMOTE, null);
		for (String ddl : new String[] { "update", "create", "create-drop", " UPDATE ", "create-only", "drop", "truncate" }) {
			assertThatThrownBy(() -> check("prod", REMOTE, ddl)).hasMessageContaining("would change the schema");
			assertThatThrownBy(() -> check("staging", REMOTE, ddl)).hasMessageContaining("would change the schema");
		}
	}

	/** Hibernate also reads its settings from JVM system properties (-Dhibernate.hbm2ddl.auto=update). */
	@Test
	void hibernateSystemPropertiesCount() {
		MockEnvironment env = new MockEnvironment().withProperty("spring.datasource.url", REMOTE)
				.withProperty("hibernate.hbm2ddl.auto", "update");
		env.setActiveProfiles("prod");
		assertThatThrownBy(() -> new StartupSafetyCheck().postProcessEnvironment(env, null))
				.hasMessageContaining("would change the schema");
		MockEnvironment scoped = new MockEnvironment().withProperty("spring.datasource.url", REMOTE)
				.withProperty("hibernate.hbm2ddl.auto.orm", "update");
		scoped.setActiveProfiles("prod");
		assertThatThrownBy(() -> new StartupSafetyCheck().postProcessEnvironment(scoped, null))
				.hasMessageContaining("would change the schema");
	}
}
