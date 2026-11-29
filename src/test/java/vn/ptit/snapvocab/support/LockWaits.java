package vn.ptit.snapvocab.support;

import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Row-lock waits on the test server, for race tests that must know another transaction is blocked before they go on.
 * MySQL: performance_schema.data_lock_waits (its information_schema.innodb_trx does not list a transaction that has
 * only read so far, even while that transaction waits for a lock; seen on 9.1).
 * MariaDB 10.11 has no data_lock_waits, and a FOR UPDATE by primary key waits while the optimizer reads the const
 * row ("Statistics" state), which INNODB_LOCK_WAITS does not show; so a locking statement still running after a
 * second counts as waiting (these are primary-key lookups that otherwise take milliseconds).
 * Server-wide: the test database runs one test at a time.
 */
public final class LockWaits {

	private LockWaits() {
	}

	public static long count(JdbcTemplate jdbc) {
		try {
			return jdbc.queryForObject("SELECT COUNT(*) FROM performance_schema.data_lock_waits", Long.class);
		} catch (BadSqlGrammarException mariaDb) {
			return jdbc.queryForObject("""
					SELECT COUNT(*) FROM information_schema.processlist
					WHERE id <> CONNECTION_ID() AND command = 'Query' AND time >= 1
					AND (info LIKE '%FOR UPDATE%' OR info LIKE '%LOCK IN SHARE MODE%')""", Long.class);
		}
	}

	/** Polls until a lock wait shows up, {@code done} turns true, or about {@code seconds} pass. True if a wait was seen. */
	public static boolean await(JdbcTemplate jdbc, int seconds, java.util.function.BooleanSupplier done)
			throws InterruptedException {
		for (int i = 0; i < seconds * 20 && !done.getAsBoolean(); i++) {
			if (count(jdbc) > 0) {
				return true;
			}
			Thread.sleep(50);
		}
		return false;
	}
}
