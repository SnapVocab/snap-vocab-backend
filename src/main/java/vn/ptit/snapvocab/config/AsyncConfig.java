package vn.ptit.snapvocab.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/** Cấu hình thực thi các tác vụ chạy ngoài luồng xử lý request. */
@Configuration
@EnableAsync
public class AsyncConfig {

}

