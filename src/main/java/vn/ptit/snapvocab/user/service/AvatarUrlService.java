package vn.ptit.snapvocab.user.service;

import vn.ptit.snapvocab.storage.service.StorageService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * Đổi dữ liệu ảnh đại diện thành URL app đọc được.
 * {@code users.avatar_url} lưu object key. Key dưới public/avatars/ dùng URL công khai ổn định, còn key riêng tư cần chữ ký.
 * Các bản ghi cũ lưu URL trực tiếp sẽ trả lại URL đó và vẫn chịu hạn của URL gốc.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AvatarUrlService {

	private final StorageService storageService;

	/** Chuyển object key thành URL ảnh để gắn vào hồ sơ, đồng thời hỗ trợ dữ liệu cũ lưu URL trực tiếp. */
	public String resolve(String stored) {
		if (!StringUtils.hasText(stored)) {
			return null;
		}
		if (stored.startsWith("http://") || stored.startsWith("https://")) {
			return stored; // Dữ liệu cũ có thể đã lưu URL trực tiếp thay vì object key.
		}
		try {
			return storageService.createDownloadUrl(stored);
		} catch (RuntimeException e) {
			// Ảnh đại diện lỗi thì cung cấp hồ sơ với ảnh rỗng để app vẫn mở được màn hình.
			log.warn("Could not sign avatar {}: {}", stored, e.getMessage());
			return null;
		}
	}
}

