package vn.ptit.snapvocab.scan.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ai-service")
@Data
public class AiServiceProperties {

	private String baseUrl;
	private int connectTimeoutMs = 5000;
	private int readTimeoutMs = 60000;

	/** Giá trị gửi trong X-Service-Token. Phải khớp SERVICE_TOKEN của AI. Nếu rỗng thì bỏ header. */
	private String serviceToken;

	/** Khóa gửi dưới dạng Bearer token khi endpoint AI yêu cầu. Bỏ header nếu rỗng. */
	private String apiKey;

	/**
	 * Số lần thử thêm khi AI chưa vào được hoặc timeout. Đặt 0 để chỉ gọi một lần.
	 */
	private int coldStartRetries = 0;

	private long retryDelayMs = 5000;

	/** Giới hạn ảnh trước khi gọi AI. Giữ cùng mức với MAX_UPLOAD_MB của dịch vụ nhận diện. */
	private int maxUploadMb = 10;

	/**
	 * Giới hạn cạnh dài của ảnh được thu nhỏ trước khi gửi. Đặt 0 để gửi ảnh nguyên bản.
	 */
	private int maxInputPx = 1400;

	/**
	 * Secret dùng để xác minh HMAC-SHA256 của callback. Dùng serviceToken nếu để rỗng.
	 */
	private String webhookSecret;

	/** Độ lệch thời gian tối đa tính bằng giây khi kiểm tra X-Webhook-Timestamp. */
	private long webhookToleranceSeconds = 300;

	/** Địa chỉ public để AI gửi kết quả webhook về backend. */
	private String callbackUrl;

	public String effectiveWebhookSecret() {
		return (webhookSecret != null && !webhookSecret.isBlank()) ? webhookSecret : serviceToken;
	}

	/** Tổng thời gian chờ AI theo cấu hình, gồm các lần thử lại và khoảng chờ giữa chúng. */
	public long maxDetectTimeMs() {
		return readTimeoutMs * (coldStartRetries + 1L) + retryDelayMs * coldStartRetries;
	}
}

