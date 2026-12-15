package vn.ptit.snapvocab.leaderboard.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.stereotype.Component;
import vn.ptit.snapvocab.leaderboard.domain.LeaderboardSnapshot;

/**
 * Điểm đọc ghi Redis của bảng xếp hạng. Lưu JSON dạng chuỗi để dữ liệu không phụ thuộc tên lớp Java.
 */
@Component
@RequiredArgsConstructor
public class LeaderboardSnapshotStore {

	private static final String LOCK_KEY = "leaderboard:v1:lock";
	private static final String STALE_KEY = "leaderboard:v1:stale";
	/** Thời gian giữ khóa đủ cho một lượt tính bảng. Redis tự nhả sau hạn nếu tiến trình dừng giữa chừng. */
	private static final Duration LOCK_LEASE = Duration.ofSeconds(60);

	private final RedissonClient redissonClient;
	private final ObjectMapper objectMapper;

	public LeaderboardSnapshot get(String key) {
		String json = redissonClient.<String>getBucket(key, StringCodec.INSTANCE).get();
		return json == null ? null : read(json);
	}

	public void put(String key, LeaderboardSnapshot snapshot, Duration ttl) {
		redissonClient.<String>getBucket(key, StringCodec.INSTANCE)
				.set(write(snapshot), ttl.toMillis(), TimeUnit.MILLISECONDS);
	}

	/** Báo mọi kỳ đang cache cần làm mới. Instance chạy lượt sau sẽ đọc được cờ này. */
	public void markStale(Duration ttl) {
		redissonClient.<String>getBucket(STALE_KEY, StringCodec.INSTANCE).set("1", ttl.toMillis(), TimeUnit.MILLISECONDS);
	}

	/** Đọc và xóa cờ làm mới của {@link #markStale} trong một thao tác. */
	public boolean takeStale() {
		return redissonClient.<String>getBucket(STALE_KEY, StringCodec.INSTANCE).getAndDelete() != null;
	}

	/** Chạy {@code work} dưới khóa làm mới dùng chung các instance. Trả null nếu hết thời gian chờ khóa. */
	public <T> T withLock(Duration wait, Supplier<T> work) {
		RLock lock = redissonClient.getLock(LOCK_KEY);
		try {
			if (!lock.tryLock(wait.toMillis(), LOCK_LEASE.toMillis(), TimeUnit.MILLISECONDS)) {
				return null;
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return null;
		}
		try {
			return work.get();
		} finally {
			if (lock.isHeldByCurrentThread()) {
				lock.unlock();
			}
		}
	}

	private LeaderboardSnapshot read(String json) {
		try {
			return objectMapper.readValue(json, LeaderboardSnapshot.class);
		} catch (JsonProcessingException e) {
			throw new IllegalStateException("Unreadable leaderboard snapshot", e);
		}
	}

	private String write(LeaderboardSnapshot snapshot) {
		try {
			return objectMapper.writeValueAsString(snapshot);
		} catch (JsonProcessingException e) {
			throw new IllegalStateException("Cannot serialize leaderboard snapshot", e);
		}
	}
}
