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
 * kiểm tra cấu hình trước khi Spring tạo bean hoặc kết nối datasource.
 * <ul>
 * <li>Phải chọn đúng một profile dev, staging hoặc prod. Bộ test dùng test. Không có profile mặc định.</li>
 * <li>Profile dev và test chỉ kết nối DB trên máy hiện tại.</li>
 * <li>Hibernate và spring.sql.init chỉ được phép ghi schema khi DB ở máy hiện tại.</li>
 * </ul>
 * Đọc biến môi trường và các tên cấu hình tương đương theo cách Spring Boot bind. Khi xung đột,
 * spring.jpa.properties ưu tiên hơn spring.jpa.hibernate.ddl-auto. Thông báo chỉ ghi profile và host
 * vì JDBC URL có thể chứa mật khẩu. Hook được đăng ký trong META-INF/spring.factories.
 */
public class StartupSafetyCheck implements EnvironmentPostProcessor, Ordered {

	static final Set<String> PROFILES = Set.of("dev", "staging", "prod", "test");
	static final Set<String> LOCAL_ONLY_PROFILES = Set.of("dev", "test");
	static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "::1", "[::1]");
	/** Chỉ các hành động Hibernate được liệt kê mới được xem là không ghi schema. Hành động lạ được xem là thao tác ghi. */
	static final Set<String> SAFE_HBM2DDL = Set.of("none", "validate", "");
	static final String HBM2DDL = "hibernate.hbm2ddl.auto";
	static final List<String> SCHEMA_ACTIONS = List.of("jakarta.persistence.schema-generation.database.action",
			"javax.persistence.schema-generation.database.action");
	/** Các tùy chọn có thể làm địa chỉ JDBC thực tế của Hikari khác giá trị thông thường. */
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
	 * Ưu tiên spring.datasource.hikari.jdbc-url nếu có, nếu không dùng spring.datasource.url.
	 * Trả null khi kiểu datasource hoặc driver không cho xác định host từ URL.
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
	 * Tìm cấu hình có thể ghi schema theo thứ tự ưu tiên lúc startup: thuộc tính hệ thống Hibernate, spring.jpa.generate-ddl rồi các thuộc tính spring.jpa.*.
	 * Kiểm tra cả cấu hình theo contributor. Project hiện không lấy giá trị từ hibernate.properties trên classpath.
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

	/** Hibernate còn đọc tùy chọn theo contributor, ví dụ hậu tố orm cho entity. */
	private static boolean keyIn(String key, String setting) {
		return key.equals(setting) || key.startsWith(setting + ".");
	}

	private static boolean schemaKey(String key) {
		return keyIn(key, HBM2DDL) || SCHEMA_ACTIONS.stream().anyMatch(action -> keyIn(key, action));
	}

	private static String normalized(Object value) {
		return value == null ? "" : value.toString().trim().toLowerCase(Locale.ROOT);
	}

	/** Lấy host từ JDBC URL. Trả null khi URL không mang host. */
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

	/** Chạy sau khi Spring đọc file cấu hình để profile và thuộc tính đã có giá trị cuối cùng. */
	@Override
	public int getOrder() {
		return Ordered.LOWEST_PRECEDENCE;
	}
}
