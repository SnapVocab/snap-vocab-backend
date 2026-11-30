package vn.ptit.snapvocab.audit;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import vn.ptit.snapvocab.audit.domain.enumeration.AuditAction;

/**
 * Each migration that rewrites chk_aal_action replaces the whole list, so whichever runs last on a database decides
 * which audit actions can be written. Every such migration still waiting for a release must allow every AuditAction,
 * or the run order narrows the CHECK and admin writes fail at their audit row (found 2026-11-29: notifications v3
 * lacked the 10 content actions, content v1 lacked SYSTEM_NOTIFICATION_REVOKED).
 * ponytail: a fixed list of pending scripts; drop a name once its migration has run everywhere.
 */
class AuditCheckListTest {

	private static final Pattern ACTION_CHECK = Pattern.compile("`action` IN \\(([^)]*)\\)");
	private static final Pattern NAME = Pattern.compile("'+([A-Z_]+)'+");

	@ParameterizedTest
	@ValueSource(strings = { "migration_admin_content_v1.sql", "migration_notifications_v3_admin_recall.sql" })
	@DisplayName("A pending migration's chk_aal_action allows every AuditAction")
	void pendingCheckListsCoverTheEnum(String script) throws Exception {
		String sql = Files.readString(Path.of("migration", script), StandardCharsets.UTF_8);
		Matcher check = ACTION_CHECK.matcher(sql);
		assertThat(check.find()).as("chk_aal_action list in %s", script).isTrue();
		Set<String> allowed = NAME.matcher(check.group(1)).results().map(m -> m.group(1)).collect(Collectors.toSet());
		Set<String> actions = Arrays.stream(AuditAction.values()).map(Enum::name).collect(Collectors.toSet());
		assertThat(allowed).as(script).containsAll(actions);
	}
}
