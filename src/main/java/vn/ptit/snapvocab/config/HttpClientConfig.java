package vn.ptit.snapvocab.config;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class HttpClientConfig {

	/** Tạo HTTP client dùng chung cho các lời gọi ra dịch vụ bên ngoài. */
	@Bean
	public HttpClient httpClient() {
		return HttpClient.newBuilder()
				.connectTimeout(Duration.ofSeconds(10))
				.build();
	}
}

