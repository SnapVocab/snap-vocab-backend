package vn.ptit.snapvocab.scan.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import vn.ptit.snapvocab.scan.config.AiServiceProperties;
import vn.ptit.snapvocab.scan.config.ScanProperties;
import vn.ptit.snapvocab.scan.domain.ScanRequest;
import vn.ptit.snapvocab.scan.domain.enumeration.ScanErrorCode;
import vn.ptit.snapvocab.scan.domain.enumeration.ScanStatus;
import vn.ptit.snapvocab.scan.repository.ScanRequestRepository;

/**
 * Chuyển các job quá hạn hoặc bị mất sang FAILED để app dừng poll và lượt scan được trả lại.
 *
 * <p>Thời gian cho phép dựa vào timeout gọi AI. Với job PENDING, tính thêm số lượt worker
 * có thể cần để xử lý hàng đợi khi các job đang chạy đều chạm timeout.
 */
@Slf4j
@Component
public class ScanRequestSweeper {

	private final ScanRequestRepository scanRequestRepository;
	private final TransactionTemplate transactionTemplate;
	private final ScanProperties scanProperties;
	private final AiServiceProperties aiServiceProperties;
	private final Clock clock;

	public ScanRequestSweeper(ScanRequestRepository scanRequestRepository,
			PlatformTransactionManager transactionManager, ScanProperties scanProperties,
			AiServiceProperties aiServiceProperties, Clock clock) {
		this.scanRequestRepository = scanRequestRepository;
		this.transactionTemplate = new TransactionTemplate(transactionManager);
		this.scanProperties = scanProperties;
		this.aiServiceProperties = aiServiceProperties;
		this.clock = clock;
	}

	/**
	 * Xử lý job mất khi một instance backend khởi động lại. PENDING luôn mất khỏi hàng đợi.
	 * Giữ PROCESSING nếu có callback vì AI service có thể vẫn đang xử lý và gửi kết quả về.
	 */
	@EventListener(ApplicationReadyEvent.class)
	public void failJobsLostOnRestart() {
		Collection<ScanStatus> lostStatuses = StringUtils.hasText(aiServiceProperties.getCallbackUrl())
				? List.of(ScanStatus.PENDING)
				: ScanStatus.ACTIVE;
		List<ScanRequest> lost = scanRequestRepository.findByStatusIn(lostStatuses);
		lost.forEach(job -> failIfStillActive(job.getId(), "Lost on server restart"));
		if (!lost.isEmpty()) {
			log.warn("Marked {} unfinished scans INTERRUPTED after restart", lost.size());
		}
	}

	@Scheduled(fixedDelayString = "${scan.sweep-interval-ms:30000}", initialDelayString = "${scan.sweep-interval-ms:30000}")
	public void failStaleJobs() {
		Instant now = clock.instant();
		List<ScanRequest> stale = new ArrayList<>();
		stale.addAll(scanRequestRepository.findByStatusAndStartedAtBefore(
				ScanStatus.PROCESSING, now.minus(maxRunTime())));
		stale.addAll(scanRequestRepository.findByStatusAndCreatedAtBefore(
				ScanStatus.PENDING, now.minus(maxQueueWait())));
		stale.forEach(job -> failIfStillActive(job.getId(), "Exceeded maximum run time"));
		if (!stale.isEmpty()) {
			log.warn("Marked {} stale scans INTERRUPTED", stale.size());
		}
	}

	/** Giới hạn thời gian PROCESSING bằng timeout gọi AI, tính cả retry, cộng khoảng đệm. */
	Duration maxRunTime() {
		return Duration.ofMillis(aiServiceProperties.maxDetectTimeMs())
				.plusSeconds(scanProperties.getStaleMarginSeconds());
	}

	/** Giới hạn thời gian PENDING dựa trên số lượt worker cần để xử lý các job đứng trước. */
	Duration maxQueueWait() {
		int rounds = (int) Math.ceil((double) scanProperties.getQueueCapacity() / Math.max(1, scanProperties.getWorkers()));
		return Duration.ofMillis(aiServiceProperties.maxDetectTimeMs()).multipliedBy(rounds)
				.plusSeconds(scanProperties.getStaleMarginSeconds());
	}

	private void failIfStillActive(String requestId, String reason) {
		try {
			transactionTemplate.executeWithoutResult(status -> scanRequestRepository.findById(requestId)
					.filter(job -> ScanStatus.ACTIVE.contains(job.getStatus()))
					.ifPresent(job -> {
						job.setStatus(ScanStatus.FAILED);
						job.setErrorCode(ScanErrorCode.INTERRUPTED);
						job.setErrorMessage(reason);
						job.setFinishedAt(clock.instant());
						scanRequestRepository.save(job);
					}));
		} catch (ObjectOptimisticLockingFailureException e) {
			log.info("Scan {} finished while being swept; keeping the worker's result", requestId);
		}
	}
}

