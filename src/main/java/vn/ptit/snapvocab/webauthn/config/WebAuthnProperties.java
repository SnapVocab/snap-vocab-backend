package vn.ptit.snapvocab.webauthn.config;

import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "webauthn")
public class WebAuthnProperties {

	/** RP ID là tên miền dùng để giới hạn nơi passkey có thể được sử dụng. */
	private String rpId = "localhost";

	/** Tên dịch vụ hiển thị khi thiết bị yêu cầu người dùng xác minh. */
	private String rpName = "SnapVocab";

	/** Danh sách origin được chấp nhận, gồm giao thức, host và cổng nếu có. */
	private List<String> allowedOrigins = new ArrayList<>(List.of(
			"http://localhost:3000",
			"http://localhost:5173",
			"http://localhost:8080"
	));

	/** Số giây challenge dùng một lần được giữ trong Redis. */
	private long challengeTtlSeconds = 300L;

	/** Thời gian chờ thao tác của trình duyệt, tính bằng mili giây. */
	private long timeoutMs = 60000L;

	/** Yêu cầu thiết bị xác minh người dùng qua cờ UV, ví dụ bằng sinh trắc học hoặc PIN. */
	private boolean requireUserVerification = true;

	/** ID ứng dụng Android dùng khi trả assetlinks.json để liên kết app với domain. */
	private String androidPackage = "com.snapvocab";

	/** Danh sách fingerprint SHA-256 của chứng chỉ ký ứng dụng Android. */
	private List<String> androidSha256Fingerprints = new ArrayList<>();

	/** ID ứng dụng iOS gồm team ID và bundle ID, dùng khi trả dữ liệu liên kết domain. */
	private String iosAppId = "";
}

