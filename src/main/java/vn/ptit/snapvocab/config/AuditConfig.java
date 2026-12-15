package vn.ptit.snapvocab.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/** Bật cơ chế ghi thời điểm tạo và sửa entity của Spring Data. */
@Configuration
@EnableJpaAuditing
public class AuditConfig {

}

