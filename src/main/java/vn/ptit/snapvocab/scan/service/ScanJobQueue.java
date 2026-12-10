package vn.ptit.snapvocab.scan.service;

import java.util.concurrent.RejectedExecutionException;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import vn.ptit.snapvocab.scan.config.ScanProperties;

/**
 * Hàng đợi scan có giới hạn, chạy trong bộ nhớ của backend.
 *
 * <p>Executor này dùng riêng cho scan. Giữ nó ngoài danh sách Spring bean để Spring Boot
 * vẫn tạo executor mặc định cho các tác vụ {@code @Async} như gửi mail.
 *
 * <p>Khi backend restart, tác vụ đang chờ trong bộ nhớ bị mất. {@link ScanRequestSweeper}
 * xử lý các bản ghi tương ứng trong DB. Luồng này giả định chỉ có một instance backend.
 */
@Component
public class ScanJobQueue implements DisposableBean {

	private final ThreadPoolTaskExecutor executor;

	public ScanJobQueue(ScanProperties properties) {
		executor = new ThreadPoolTaskExecutor();
		executor.setCorePoolSize(properties.getWorkers());
		executor.setMaxPoolSize(properties.getWorkers());
		executor.setQueueCapacity(properties.getQueueCapacity());
		executor.setThreadNamePrefix("scan-");
		executor.initialize();
	}

	/** @throws RejectedExecutionException nếu hàng đợi đã đầy. */
	public void submit(Runnable job) {
		executor.execute(job);
	}

	@Override
	public void destroy() {
		executor.shutdown();
	}
}

