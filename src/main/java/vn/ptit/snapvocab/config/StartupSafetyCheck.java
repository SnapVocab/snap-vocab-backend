package vn.ptit.snapvocab.config;

import java.net.URI;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateProperties;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateSettings;
import org.springframework.boot.autoconfigure.orm.jpa.JpaProperties;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;

/**
 * SEC-01: refuse to start before any bean (so before any datasource connection) when the environment is unsafe.
 * <ul>
 * <li>Exactly one known profile must be active: dev, staging, prod (test for the test suite). No default.</li>
 * <li>dev and test only talk to a database on this machine.</li>
 * <li>No profile lets Hibernate or spring.sql.init write the schema of a non-local database.</li>
 * </ul>
 * Settings are read the way Spring Boot binds them (relaxed names, env vars, spring.jpa.properties winning over
 * spring.jpa.hibernate.ddl-auto), so an alias cannot slip past. Messages name the profile and the database host only,
 * never the URL (it can carry a password). A remote database for dev is not supported; using one needs its own
 * approved mechanism. Registered in META-INF/spring.factories.
 */
public class StartupSafetyCheck implements EnvironmentPostProcessor, Ordered {

	static final Set<String> PROFILES = Set.of("dev", "staging", "prod", "test");
	static final Set<String> LOCAL_ONLY_PROFILES = Set.of("dev", "test");
	static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "::1", "[::1]");
	/** Allowlist: Hibernate keeps adding actions (create-only, truncate...), so anything else counts as writing. */
	static final Set<String> SAFE_HBM2DDL = Set.of("none", "validate", "");
	static final String HBM2DDL = "hibernate.hbm2ddl.auto";
	static final List<String> SCHEMA_ACTIONS = List.of("jakarta.persistence.schema-generation.database.action",
			"javax.persistence.schema-generation.database.action");
	/** Settings that make Hikari connect somewhere other than its JDBC URL. */
	static final List<String> TARGET_OVERRIDES = List.of("spring.datasource.jndi-name",
			"spring.datasource.hikari.data-source-class-name", "spring.datasource.hikari.data-source-j-n-d-i");

	@Override
	public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
		String[] active = environment.getActiveProfiles();
		if (active.length != 1 || !PROFILES.contains(active[0])) {
			throw new IllegalStateException("SEC-01: refusing to start. Set SPRING_PROFILES_ACTIVE to exactly one of "
					+ "dev, staging, prod; active profiles are " + Arrays.toString(active) + ".");
		}
		String profile = active[0];
		Binder binder = Binder.get(environment);
		String host = databaseHost(binder);
		boolean local = host != null && LOCAL_HOSTS.contains(host.toLowerCase(Locale.ROOT));
		if (!local && LOCAL_ONLY_PROFILES.contains(profile)) {
			throw new IllegalStateException("SEC-01: refusing to start. Profile '" + profile
					+ "' only connects to a local database; datasource host is " + host + ".");
		}
		String writer = schemaWriter(binder, environment);
		if (!local && writer != null) {
			throw new IllegalStateException("SEC-01: refusing to start. " + writer
					+ " would change the schema of the non-local database at " + host + "; use validate.");
		}
	}

	/**
	 * Host Hikari will connect to: spring.datasource.hikari.jdbc-url when set (it overrides spring.datasource.url),
	 * else spring.datasource.url. Null when it cannot be told from a URL (DataSource class, JNDI, driver properties).
	 */
	static String databaseHost(Binder binder) {
		boolean overridden = TARGET_OVERRIDES.stream().anyMatch(name -> binder.bind(name, String.class).isBound())
				|| binder.bind("spring.datasource.hikari.data-source-properties", Bindable.mapOf(String.class, String.class))
						.isBound();
		if (overridden) {
			return null;
		}
		return host(binder.bind("spring.datasource.hikari.jdbc-url", String.class)
				.orElseGet(() -> binder.bind("spring.datasource.url", String.class).orElse(null)));
	}

	/**
	 * The setting that would write the schema, or null. Same precedence as the real startup: Hibernate's own system
	 * properties, then spring.jpa.generate-ddl (vendor adapter), then Boot's merged spring.jpa.* settings on top.
	 * Every key of the schema-setting families is checked, contributor-scoped ones included. Not covered: a
	 * hibernate.properties file on the classpath (none in this project).
	 */
	static String schemaWriter(Binder binder, ConfigurableEnvironment environment) {
		Map<String, Object> settings = new HashMap<>();
		for (PropertySource<?> source : environment.getPropertySources()) {
			if (source instanceof EnumerablePropertySource<?> enumerable) {
				for (String key : enumerable.getPropertyNames()) {
					if (schemaKey(key)) {
						settings.putIfAbsent(key, environment.getProperty(key));
					}
				}
			}
		}
		JpaProperties jpa = binder.bindOrCreate("spring.jpa", JpaProperties.class);
		if (jpa.isGenerateDdl()) {
			settings.put(HBM2DDL, "update");
		}
		settings.putAll(binder.bindOrCreate("spring.jpa.hibernate", HibernateProperties.class)
				.determineHibernateProperties(jpa.getProperties(), new HibernateSettings().ddlAuto(() -> "none")));

		for (Map.Entry<String, Object> setting : settings.entrySet()) {
			String key = setting.getKey();
			String value = normalized(setting.getValue());
			if (keyIn(key, HBM2DDL) && !SAFE_HBM2DDL.contains(value)) {
				return key.equals(HBM2DDL) ? "ddl-auto '" + value + "'" : key + " '" + value + "'";
			}
			if (SCHEMA_ACTIONS.stream().anyMatch(action -> keyIn(key, action)) && !value.isEmpty() && !value.equals("none")) {
				return key + " '" + value + "'";
			}
		}
		String sqlInit = normalized(binder.bind("spring.sql.init.mode", String.class).orElse(null));
		return sqlInit.equals("always") ? "spring.sql.init.mode 'always'" : null;
	}

	/** Hibernate reads each schema setting also per contributor, as {@code <setting>.<contributor>} ("orm" for entities). */
	private static boolean keyIn(String key, String setting) {
		return key.equals(setting) || key.startsWith(setting + ".");
	}

	private static boolean schemaKey(String key) {
		return keyIn(key, HBM2DDL) || SCHEMA_ACTIONS.stream().anyMatch(action -> keyIn(key, action));
	}

	private static String normalized(Object value) {
		return value == null ? "" : value.toString().trim().toLowerCase(Locale.ROOT);
	}

	/** Host of a JDBC URL such as jdbc:mariadb://host:3306/db, or null when it has none. */
	static String host(String jdbcUrl) {
		if (jdbcUrl == null || !jdbcUrl.startsWith("jdbc:")) {
			return null;
		}
		try {
			return URI.create(jdbcUrl.substring("jdbc:".length())).getHost();
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/** After the config files are read (ConfigDataEnvironmentPostProcessor), so profiles and properties are final. */
	@Override
	public int getOrder() {
		return Ordered.LOWEST_PRECEDENCE;
	}
}
