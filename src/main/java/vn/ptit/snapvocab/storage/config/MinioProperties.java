package vn.ptit.snapvocab.storage.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "minio")
@Data
public class MinioProperties {

	private String endpoint;
	/** Địa chỉ S3 tùy chọn cho backend. URL trả cho client vẫn dùng endpoint công khai. */
	private String internalEndpoint;
	private String region = "us-east-1";
	private String accessKey;
	private String secretKey;
	private String bucket;

	/** Địa chỉ gốc công khai của bucket. Nếu để trống, dùng endpoint và tên bucket. */
	private String publicBaseUrl;
}

