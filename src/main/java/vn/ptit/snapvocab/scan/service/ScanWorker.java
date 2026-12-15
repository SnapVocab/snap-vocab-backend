package vn.ptit.snapvocab.scan.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.ptit.snapvocab.scan.domain.ScanRequest;
import vn.ptit.snapvocab.scan.domain.dto.scan.AiDetectResponseDTO;
import vn.ptit.snapvocab.scan.domain.dto.scan.DetectionDTO;
import vn.ptit.snapvocab.scan.domain.dto.scan.ScanDetectionsDTO;
import vn.ptit.snapvocab.scan.domain.dto.scan.ScanImage;
import vn.ptit.snapvocab.scan.domain.dto.scan.ScanWebhookPayloadDTO;
import vn.ptit.snapvocab.scan.domain.enumeration.ScanErrorCode;
import vn.ptit.snapvocab.scan.domain.enumeration.ScanStatus;
import vn.ptit.snapvocab.scan.repository.ScanRequestRepository;
import vn.ptit.snapvocab.scan.exception.ScanException;
import vn.ptit.snapvocab.storage.service.StorageService;

/**
 * Xử lý job scan theo thứ tự PENDING → PROCESSING → DONE hoặc FAILED.
 *
 * <p>Mỗi lần đổi trạng thái có transaction ngắn riêng. Trong lúc chờ AI, các transaction đó đã đóng.
 * Nếu sweeper đã chuyển job sang FAILED, kiểm tra trạng thái và optimistic locking giữ lại kết quả đó.
 */
@Slf4j
@Component
public class ScanWorker {

	private final ScanRequestRepository scanRequestRepository;
	private final StorageService storageService;
	private final AiDetectionService aiDetectionService;
	private final ScanResultAssembler resultAssembler;
	private final ScanDetectionRecorder detectionRecorder;
	private final ScanNotificationService scanNotificationService;
	private final ObjectMapper objectMapper;
	private final TransactionTemplate transactionTemplate;
	private final Clock clock;

	public ScanWorker(ScanRequestRepository scanRequestRepository, StorageService storageService,
			AiDetectionService aiDetectionService, ScanResultAssembler resultAssembler,
			ScanDetectionRecorder detectionRecorder, ObjectMapper objectMapper,
			PlatformTransactionManager transactionManager, Clock clock) {
		this(scanRequestRepository, storageService, aiDetectionService, resultAssembler,
				detectionRecorder, null, objectMapper, transactionManager, clock);
	}

	@Autowired
	public ScanWorker(ScanRequestRepository scanRequestRepository, StorageService storageService,
			AiDetectionService aiDetectionService, ScanResultAssembler resultAssembler,
			ScanDetectionRecorder detectionRecorder, ScanNotificationService scanNotificationService,
			ObjectMapper objectMapper, PlatformTransactionManager transactionManager, Clock clock) {
		this.scanRequestRepository = scanRequestRepository;
		this.storageService = storageService;
		this.aiDetectionService = aiDetectionService;
		this.resultAssembler = resultAssembler;
		this.detectionRecorder = detectionRecorder;
		this.scanNotificationService = scanNotificationService;
		this.objectMapper = objectMapper;
		this.transactionTemplate = new TransactionTemplate(transactionManager);
		this.clock = clock;
	}

	/** Worker nhận job PENDING từ queue và chọn cách nhận kết quả AI theo cấu hình callback. */
	public void process(String requestId) {
		MDC.put("requestId", requestId);
		try {
			// Đổi sang PROCESSING trước khi gọi AI để poll và sweeper thấy job đã bắt đầu.
			ScanRequest job = start(requestId);
			if (job == null) {
				return;
			}
			try {
				// Có callback URL thì chỉ giao job cho AI. Nếu không có, worker đợi HTTP response ngay trong task.
				if (aiDetectionService.isAsyncEnabled()) {
					dispatchAsync(job);
				} else {
					runDetection(requestId, () -> detectFromStorage(job));
				}
			} catch (ScanException e) {
				// Lỗi đã được ghi trong job. App sẽ đọc khi poll.
			}
		} finally {
			MDC.remove("requestId");
		}
	}

	/**
	 * Luồng multipart cũ tạo job ở PROCESSING ngay từ lúc giữ quota.
	 * Backend chờ AI xử lý rồi trả kết quả trong cùng request.
	 *
	 * @throws ScanException sau khi đã ghi lỗi vào job.
	 */
	public AiDetectResponseDTO runSync(String requestId, ScanImage image) {
		MDC.put("requestId", requestId);
		try {
			return runDetection(requestId, () -> aiDetectionService.detect(image, requestId));
		} finally {
			MDC.remove("requestId");
		}
	}

	/**
	 * Queue đã từ chối tác vụ. Chuyển job sang FAILED để app không đợi tiếp và lượt này không chiếm quota.
	 */
	public void markRejected(String requestId) {
		finish(requestId, ScanStatus.PENDING, r -> {
			r.setStatus(ScanStatus.FAILED);
			r.setErrorCode(ScanErrorCode.AI_QUEUE_FULL);
			r.setErrorMessage("Rejected: scan queue full");
		});
	}

	/** Đọc trạng thái do AI gửi và chuyển sang nhánh lưu kết quả hoặc ghi lỗi. */
	public void handleWebhook(ScanWebhookPayloadDTO payload) {
		String requestId = payload.requestId();
		MDC.put("requestId", requestId);
		try {
			if ("DONE".equalsIgnoreCase(payload.status())) {
				complete(requestId, payload.modelVersion(), payload.processingTimeMs(),
						payload.imageWidth(), payload.imageHeight(), payload.detections());
			} else {
				ScanErrorCode code = mapWebhookErrorCode(payload.errorCode());
				String msg = payload.errorMessage() != null ? payload.errorMessage() : "AI webhook reported failure";
				log.warn("Scan {} failed via webhook with {}: {}", requestId, code, msg);
				fail(requestId, code, msg);
			}
		} finally {
			MDC.remove("requestId");
		}
	}

	/** Lọc detection, chốt trạng thái DONE, ghi dữ liệu thống kê và gửi thông báo nếu có. */
	public void complete(String requestId, String modelVersion, long processingTimeMs,
			int imageWidth, int imageHeight, List<DetectionDTO> rawDetections) {
		try {
			ScanDetectionsDTO detections = new ScanDetectionsDTO(
					imageWidth, imageHeight,
					resultAssembler.filter(rawDetections != null ? rawDetections : List.of()));
			// Lưu khung và nhãn để phục vụ các lần poll. Nghĩa từ điển sẽ được ghép khi app đọc.
			// Ví dụ nhãn coffee mug và khung ảnh được lưu ngay. Nghĩa cốc chỉ được ghép ở lượt app đọc kết quả.
			String json = objectMapper.writeValueAsString(detections);
			Set<String> knownWords = detectionRecorder.knownWords(detections.detections());
			ScanRequest savedJob = finish(requestId, ScanStatus.PROCESSING, r -> {
				r.setStatus(ScanStatus.DONE);
				r.setResultJson(json);
				r.setDetectionCount(detections.detections().size());
				r.setModelVersion(modelVersion);
				r.setProcessingTimeMs(processingTimeMs);
				// Ghi nhãn cho thống kê admin trong cùng transaction chuyển job sang DONE.
				detectionRecorder.save(r, detections.detections(), knownWords);
			});
			if (savedJob != null && scanNotificationService != null) {
				try {
					scanNotificationService.notifyScanCompleted(savedJob);
				} catch (RuntimeException e) {
					log.warn("Failed to send completion notification for scan {}", requestId, e);
				}
			}
		} catch (JsonProcessingException e) {
			log.error("Scan {} failed to serialize detections", requestId, e);
			fail(requestId, ScanErrorCode.AI_ERROR, e.getMessage());
			throw new ScanException(ScanErrorCode.AI_ERROR, "Scan " + requestId + " failed unexpectedly", e);
		}
	}

	private static ScanErrorCode mapWebhookErrorCode(String aiCode) {
		if ("INVALID_IMAGE".equals(aiCode)) {
			return ScanErrorCode.INVALID_IMAGE;
		}
		if ("MODEL_NOT_READY".equals(aiCode)) {
			return ScanErrorCode.AI_UNAVAILABLE;
		}
		if ("AI_TIMEOUT".equals(aiCode)) {
			return ScanErrorCode.AI_TIMEOUT;
		}
		return ScanErrorCode.AI_ERROR;
	}

	private AiDetectResponseDTO runDetection(String requestId, Supplier<AiDetectResponseDTO> detector) {
		try {
			AiDetectResponseDTO response = detector.get();
			complete(requestId, response.modelVersion(), response.processingTimeMs(),
					response.imageWidth(), response.imageHeight(), response.detections());
			return response;
		} catch (ScanException e) {
			log.warn("Scan {} failed with {}: {}", requestId, e.getCode(), e.getMessage());
			fail(requestId, e.getCode(), e.getMessage());
			throw e;
		} catch (RuntimeException e) {
			log.error("Scan {} failed unexpectedly", requestId, e);
			fail(requestId, ScanErrorCode.AI_ERROR, e.getMessage());
			throw new ScanException(ScanErrorCode.AI_ERROR, "Scan " + requestId + " failed unexpectedly", e);
		}
	}

	/**
	 * Chuyển PENDING sang PROCESSING và ghi thời điểm bắt đầu.
	 * Trả null nếu job đã bị xóa hoặc đã rời PENDING, ví dụ do sweeper xử lý trước.
	 */
	private ScanRequest start(String requestId) {
		return transactionTemplate.execute(status -> {
			ScanRequest job = scanRequestRepository.findById(requestId).orElse(null);
			if (job == null || job.getStatus() != ScanStatus.PENDING) {
				log.warn("Scan {} skipped: {}", requestId, job == null ? "not found" : job.getStatus());
				return null;
			}
			job.setStatus(ScanStatus.PROCESSING);
			job.setStartedAt(clock.instant());
			return scanRequestRepository.save(job);
		});
	}

	/** Gửi URL đọc ảnh và requestId sang AI, để callback cập nhật trạng thái ở lượt sau. */
	private void dispatchAsync(ScanRequest job) {
		String requestId = job.getId();
		try {
			aiDetectionService.submitByUrl(resolveDownloadUrl(job), requestId);
		} catch (ScanException e) {
			log.warn("Scan {} async dispatch failed with {}: {}", requestId, e.getCode(), e.getMessage());
			fail(requestId, e.getCode(), e.getMessage());
			throw e;
		} catch (RuntimeException e) {
			log.error("Scan {} async dispatch failed unexpectedly", requestId, e);
			fail(requestId, ScanErrorCode.AI_ERROR, e.getMessage());
			throw new ScanException(ScanErrorCode.AI_ERROR, "Scan " + requestId + " failed unexpectedly", e);
		}
	}

	private AiDetectResponseDTO detectFromStorage(ScanRequest job) {
		return aiDetectionService.detectByUrl(resolveDownloadUrl(job), job.getId());
	}

	/** Kiểm tra objectKey rồi lấy URL đọc ảnh cho dịch vụ AI. */
	private String resolveDownloadUrl(ScanRequest job) {
		String key = job.getObjectKey();
		if (key == null || ScanObjectKeys.contentTypeOf(key).isEmpty()) {
			throw new ScanException(ScanErrorCode.INVALID_IMAGE, "Unsupported key " + key);
		}
		return storageService.createDownloadUrl(key);
	}

	/** Chốt FAILED và ghi errorCode nếu job vẫn đang PROCESSING. */
	private void fail(String requestId, ScanErrorCode code, String message) {
		finish(requestId, ScanStatus.PROCESSING, r -> {
			r.setStatus(ScanStatus.FAILED);
			r.setErrorCode(code);
			r.setErrorMessage(truncate(message));
		});
	}

	/**
	 * Chốt trạng thái job trong transaction riêng. Callback đến muộn hoặc lặp lại
	 * sẽ bỏ qua nếu job đã rời trạng thái {@code expected}. @Version xử lý tranh chấp khi hai lượt ghi cùng lúc.
	 */
	private ScanRequest finish(String requestId, ScanStatus expected, Consumer<ScanRequest> update) {
		try {
			return transactionTemplate.execute(status -> {
				ScanRequest job = scanRequestRepository.findById(requestId).orElse(null);
				if (job == null || job.getStatus() != expected) {
					log.warn("Scan {} result dropped: already {}", requestId,
							job == null ? "deleted" : job.getStatus());
					return null;
				}
				update.accept(job);
				job.setFinishedAt(clock.instant());
				return scanRequestRepository.save(job);
			});
		} catch (ObjectOptimisticLockingFailureException e) {
			log.warn("Scan {} result dropped: the sweeper finished it first", requestId);
			return null;
		}
	}

	private static String truncate(String message) {
		if (message == null) {
			return null;
		}
		return message.length() <= 1000 ? message : message.substring(0, 1000);
	}
}

