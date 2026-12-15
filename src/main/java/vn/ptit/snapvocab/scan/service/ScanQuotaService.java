package vn.ptit.snapvocab.scan.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.ptit.snapvocab.scan.config.ScanProperties;
import vn.ptit.snapvocab.scan.domain.ScanRequest;
import vn.ptit.snapvocab.scan.domain.dto.scan.ScanQuotaDTO;
import vn.ptit.snapvocab.scan.domain.enumeration.ScanErrorCode;
import vn.ptit.snapvocab.scan.domain.enumeration.ScanStatus;
import vn.ptit.snapvocab.scan.repository.ScanRequestRepository;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.scan.exception.ScanException;

/**
 * Đếm quota theo trạng thái trong bảng scan_requests. PENDING, PROCESSING và DONE chiếm lượt.
 * Job chuyển sang FAILED sẽ tự được loại khỏi phép đếm.
 */
@Service
public class ScanQuotaService {

	private static final long LOCK_WAIT_SECONDS = 5;
	private static final long LOCK_LEASE_SECONDS = 15;

	private final ScanRequestRepository scanRequestRepository;
	private final UserRepository userRepository;
	private final RedissonClient redissonClient;
	private final TransactionTemplate transactionTemplate;
	private final ScanProperties properties;
	private final Clock clock;

	public ScanQuotaService(ScanRequestRepository scanRequestRepository, UserRepository userRepository,
			RedissonClient redissonClient, PlatformTransactionManager transactionManager,
			ScanProperties properties, Clock clock) {
		this.scanRequestRepository = scanRequestRepository;
		this.userRepository = userRepository;
		this.redissonClient = redissonClient;
		this.transactionTemplate = new TransactionTemplate(transactionManager);
		this.properties = properties;
		this.clock = clock;
	}

	/** Tính giới hạn, lượt đã dùng, lượt còn lại và mốc reset theo múi giờ cấu hình. */
	public ScanQuotaDTO quota(Long userId) {
		int used = (int) countToday(userId);
		int limit = properties.getQuotaPerDay();
		return new ScanQuotaDTO(limit, used, Math.max(0, limit - used), startOfDay(1));
	}

	/**
	 * Kiểm tra số lượt còn lại rồi ghi ScanRequest để giữ lượt cho user.
	 *
	 * <p>Ví dụ user đã dùng 19/20 lượt: khóa Redis theo user buộc hai request gửi cùng lúc
	 * phải lần lượt đếm quota. Request đầu commit job trước khi nhả khóa, nên request sau
	 * sẽ thấy đã dùng đủ 20 lượt.
	 *
	 * @param userId người đang yêu cầu scan.
	 * @param objectKey key ảnh trên MinIO, có thể null nếu ảnh được gửi theo luồng multipart cũ.
	 * @param initialStatus PENDING cho job xếp hàng, PROCESSING cho luồng multipart cũ.
	 * @return ScanRequest đã được ghi vào DB.
	 * @throws ScanException nếu hết quota hoặc không lấy được khóa để giữ lượt.
	 */
	public ScanRequest reserve(Long userId, String objectKey, ScanStatus initialStatus) {
		RLock lock = redissonClient.getLock("scan:quota-lock:" + userId);
		boolean locked;
		try {
			locked = lock.tryLock(LOCK_WAIT_SECONDS, LOCK_LEASE_SECONDS, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new ScanException(ScanErrorCode.AI_UNAVAILABLE, "Interrupted waiting for quota lock", e);
		}
		if (!locked) {
			throw new ScanException(ScanErrorCode.AI_QUEUE_FULL, "Quota lock busy for user " + userId);
		}
		try {
			ScanRequest reserved = transactionTemplate.execute(status -> {
				if (quota(userId).remaining() <= 0) {
					// Ghi lần bị từ chối để admin thống kê lượt hết quota. Trạng thái FAILED không chiếm lượt.
					scanRequestRepository.save(ScanRequest.builder()
							.id(UUID.randomUUID().toString())
							.user(userRepository.getReferenceById(userId))
							.status(ScanStatus.FAILED)
							.errorCode(ScanErrorCode.QUOTA_EXCEEDED)
							.errorMessage("Daily scan quota used up")
							.finishedAt(clock.instant())
							.build());
					return null;
				}
				return scanRequestRepository.save(ScanRequest.builder()
						.id(UUID.randomUUID().toString())
						.user(userRepository.getReferenceById(userId))
						.objectKey(objectKey)
						.status(initialStatus)
						.startedAt(initialStatus == ScanStatus.PROCESSING ? clock.instant() : null)
						.build());
			});
			if (reserved == null) {
				// Ném lỗi sau khi transaction đã commit để giữ lại bản ghi hết lượt cho admin.
				throw new ScanException(ScanErrorCode.QUOTA_EXCEEDED,
						"Daily scan quota used up for user " + userId, quota(userId), null);
			}
			return reserved;
		} finally {
			lock.unlock();
		}
	}

	private long countToday(Long userId) {
		return scanRequestRepository.countUsedSince(
				userId, ScanStatus.COUNTED, startOfDay(0));
	}

	/** Lấy đầu ngày theo múi giờ tính quota, dịch {@code daysFromToday} ngày so với hôm nay. */
	private Instant startOfDay(int daysFromToday) {
		ZoneId zone = ZoneId.of(properties.getZone());
		return LocalDate.now(clock.withZone(zone)).plusDays(daysFromToday).atStartOfDay(zone).toInstant();
	}
}

