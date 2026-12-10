package vn.ptit.snapvocab.scan.service.impl;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.Locale;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vn.ptit.snapvocab.scan.config.AiServiceProperties;
import vn.ptit.snapvocab.scan.domain.dto.scan.AiDetectAsyncRequestDTO;
import vn.ptit.snapvocab.scan.domain.dto.scan.AiDetectAsyncResponseDTO;
import vn.ptit.snapvocab.scan.domain.dto.scan.AiDetectResponseDTO;
import vn.ptit.snapvocab.scan.domain.dto.scan.AiDetectUrlRequestDTO;
import vn.ptit.snapvocab.scan.domain.dto.scan.AiErrorResponseDTO;
import vn.ptit.snapvocab.scan.domain.dto.scan.ScanImage;
import vn.ptit.snapvocab.scan.domain.enumeration.ScanErrorCode;
import vn.ptit.snapvocab.scan.service.AiDetectionService;
import vn.ptit.snapvocab.scan.service.ScanImageDownscaler;
import vn.ptit.snapvocab.scan.exception.ScanException;

/**
 * Gọi AI service và ánh xạ lỗi sang {@link ScanException} để app xử lý theo errorCode.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiDetectionServiceImpl implements AiDetectionService {

	private static final ObjectMapper ERROR_READER = new ObjectMapper()
			.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

	private final RestClient aiServiceRestClient;
	private final AiServiceProperties properties;

	/** Thu nhỏ ảnh multipart nếu cần trước khi gọi AI nhận diện đồng bộ. */
	@Override
	public AiDetectResponseDTO detect(ScanImage original, String requestId) {
		ScanImage image = ScanImageDownscaler.fit(original, properties.getMaxInputPx());
		AiDetectResponseDTO response = sendWithRetries(() -> send(image, requestId), requestId);
		log.info("scan request_id={} model={} objects={} ai_time_ms={} sent_bytes={} original_bytes={}",
				requestId, response.modelVersion(), response.detections().size(), response.processingTimeMs(),
				image.bytes().length, original.bytes().length);
		return response;
	}

	/** Gọi AI đọc ảnh từ URL storage và trả kết quả trong cùng lượt gọi. */
	@Override
	public AiDetectResponseDTO detectByUrl(String imageUrl, String requestId) {
		AiDetectResponseDTO response = sendWithRetries(() -> sendUrl(imageUrl, requestId), requestId);
		log.info("scan request_id={} model={} objects={} ai_time_ms={} mode=url",
				requestId, response.modelVersion(), response.detections().size(), response.processingTimeMs());
		return response;
	}

	/** Chọn nhánh webhook khi backend có cấu hình URL nhận callback. */
	@Override
	public boolean isAsyncEnabled() {
		// Có URL callback thì worker gửi job sang AI rồi chờ webhook. Nếu để trống, worker chờ kết quả trực tiếp.
		return StringUtils.hasText(properties.getCallbackUrl());
	}

	/** Gửi requestId, URL ảnh và URL callback để AI tiếp nhận job. */
	@Override
	public void submitByUrl(String imageUrl, String requestId) {
		AiDetectAsyncResponseDTO response = sendWithRetries(() -> sendAsync(imageUrl, requestId), requestId);
		log.info("scan request_id={} ai_status={} mode=async", requestId, response.status());
	}

	/**
	 * Worker AI có thể đang khởi động. Chỉ thử lại AI_UNAVAILABLE hoặc AI_TIMEOUT nếu cấu hình còn lượt retry.
	 */
	private <T> T sendWithRetries(Supplier<T> call, String requestId) {
		for (int attempt = 0;; attempt++) {
			try {
				return call.get();
			} catch (ScanException e) {
				boolean notThereYet = e.getCode() == ScanErrorCode.AI_UNAVAILABLE
						|| e.getCode() == ScanErrorCode.AI_TIMEOUT;
				if (!notThereYet || attempt >= properties.getColdStartRetries()) {
					throw e;
				}
				log.warn("Scan {} attempt {} failed with {}, retrying", requestId, attempt + 1, e.getCode());
				try {
					Thread.sleep(properties.getRetryDelayMs());
				} catch (InterruptedException interrupted) {
					Thread.currentThread().interrupt();
					throw e;
				}
			}
		}
	}

	private AiDetectResponseDTO send(ScanImage image, String requestId) {
		MultipartBodyBuilder body = new MultipartBodyBuilder();
		// Đặt Content-Type cho phần file. Nếu tên file không có đuôi, kiểu suy ra có thể là application/octet-stream và bị AI từ chối.
		body.part("file", new ByteArrayResource(image.bytes()))
				.filename(image.filename())
				.contentType(MediaType.parseMediaType(image.contentType()));

		AiDetectResponseDTO response = executePost(
				"/api/v1/detect", MediaType.MULTIPART_FORM_DATA, body.build(), AiDetectResponseDTO.class, requestId);
		if (response == null || response.detections() == null) {
			throw new ScanException(ScanErrorCode.AI_ERROR, "Empty AI response for request " + requestId);
		}
		return response;
	}

	private AiDetectResponseDTO sendUrl(String imageUrl, String requestId) {
		AiDetectResponseDTO response = executePost(
				"/api/v1/detect-url", MediaType.APPLICATION_JSON,
				new AiDetectUrlRequestDTO(imageUrl), AiDetectResponseDTO.class, requestId);
		if (response == null || response.detections() == null) {
			throw new ScanException(ScanErrorCode.AI_ERROR, "Empty AI response for request " + requestId);
		}
		return response;
	}

	private AiDetectAsyncResponseDTO sendAsync(String imageUrl, String requestId) {
		AiDetectAsyncResponseDTO response = executePost(
				"/api/v1/detect-async", MediaType.APPLICATION_JSON,
				new AiDetectAsyncRequestDTO(requestId, imageUrl, properties.getCallbackUrl()),
				AiDetectAsyncResponseDTO.class, requestId);
		if (response == null || !StringUtils.hasText(response.status())) {
			throw new ScanException(ScanErrorCode.AI_ERROR, "Empty AI async response for request " + requestId);
		}
		return response;
	}

	private <T> T executePost(String uri, MediaType contentType, Object body, Class<T> responseType, String requestId) {
		try {
			return aiServiceRestClient.post()
					.uri(uri)
					.contentType(contentType)
					.headers(h -> {
						h.set("X-Request-Id", requestId);
						if (StringUtils.hasText(properties.getServiceToken())) {
							h.set("X-Service-Token", properties.getServiceToken());
						}
						if (StringUtils.hasText(properties.getApiKey())) {
							h.setBearerAuth(properties.getApiKey());
						}
					})
					.body(body)
					.retrieve()
					.onStatus(HttpStatusCode::isError, (req, res) -> {
						throw toScanException(res, requestId);
					})
					.body(responseType);
		} catch (ResourceAccessException e) {
			throw isReadTimeout(e)
					? new ScanException(ScanErrorCode.AI_TIMEOUT,
							"AI service timed out for request " + requestId, e)
					: new ScanException(ScanErrorCode.AI_UNAVAILABLE,
							"AI service unreachable for request " + requestId, e);
		} catch (RestClientException e) {
			throw new ScanException(ScanErrorCode.AI_ERROR,
					"Unreadable AI response for request " + requestId, e);
		}
	}

	private ScanException toScanException(ClientHttpResponse res, String requestId) throws IOException {
		HttpStatusCode status = res.getStatusCode();
		AiErrorResponseDTO.Detail detail = readError(res);
		String aiCode = detail != null ? detail.code() : null;
		String message = "AI service returned " + status.value() + " " + aiCode
				+ (detail != null ? " (" + detail.message() + ")" : "") + " for request " + requestId;

		ScanErrorCode code;
		if ("INVALID_IMAGE".equals(aiCode)) {
			code = ScanErrorCode.INVALID_IMAGE;
		} else if ("QUEUE_FULL".equals(aiCode)) {
			code = ScanErrorCode.AI_QUEUE_FULL;
		} else if ("MODEL_NOT_READY".equals(aiCode) || status.value() == 503 || isGatewayError(status, detail)) {
			code = ScanErrorCode.AI_UNAVAILABLE;
		} else {
			// Lỗi model, request sai định dạng hoặc token không khớp đều thuộc nhóm AI_ERROR.
			code = ScanErrorCode.AI_ERROR;
		}
		return new ScanException(code, message);
	}

	/**
	 * Phản hồi không có dạng JSON của AI có thể do lớp gateway trả, ví dụ chưa có worker. Lỗi khóa bị từ chối vẫn là AI_ERROR.
	 */
	private boolean isGatewayError(HttpStatusCode status, AiErrorResponseDTO.Detail detail) {
		return detail == null && status.value() != 401 && status.value() != 403;
	}

	private AiErrorResponseDTO.Detail readError(ClientHttpResponse res) {
		try {
			AiErrorResponseDTO body = ERROR_READER.readValue(res.getBody(), AiErrorResponseDTO.class);
			return body != null ? body.error() : null;
		} catch (IOException | RuntimeException e) {
			return null; // Phản hồi không đúng định dạng đã thỏa thuận, ví dụ trang HTML từ proxy. Phân loại lỗi qua HTTP status.
		}
	}

	/**
	 * Timeout lúc kết nối được xếp vào nhóm không truy cập được AI. Timeout lúc đọc phản hồi được xếp vào nhóm AI xử lý quá lâu.
	 */
	private boolean isReadTimeout(ResourceAccessException e) {
		if (!(e.getCause() instanceof SocketTimeoutException timeout)) {
			return false;
		}
		String message = timeout.getMessage();
		return message == null || !message.toLowerCase(Locale.ROOT).contains("connect");
	}
}

