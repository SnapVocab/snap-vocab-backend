package vn.ptit.snapvocab.scan.service;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Quy ước key ảnh scan là {@code scans/{userId}/{uuid}.{ext}}. User ID dùng để kiểm tra phạm vi truy cập.
 * Worker lấy loại ảnh từ phần mở rộng đã chọn lúc cấp key.
 */
public final class ScanObjectKeys {

	private static final Map<String, String> EXTENSION_BY_TYPE = Map.of(
			"image/jpeg", "jpg",
			"image/png", "png",
			"image/webp", "webp");

	private ScanObjectKeys() {
	}

	public static boolean isSupportedType(String contentType) {
		return contentType != null && EXTENSION_BY_TYPE.containsKey(contentType.toLowerCase(Locale.ROOT));
	}

	public static String newKey(Long userId, String contentType) {
		return prefix(userId) + UUID.randomUUID() + "." + EXTENSION_BY_TYPE.get(contentType.toLowerCase(Locale.ROOT));
	}

	/**
	 * Chấp nhận key có prefix user phù hợp và phần mở rộng ảnh được hỗ trợ. Loại đường dẫn lồng hoặc có đoạn dấu chấm bất thường.
	 */
	public static boolean belongsTo(String objectKey, Long userId) {
		return objectKey != null
				&& objectKey.startsWith(prefix(userId))
				&& objectKey.indexOf('/', prefix(userId).length()) < 0
				&& !objectKey.contains("..")
				&& contentTypeOf(objectKey).isPresent();
	}

	public static Optional<String> contentTypeOf(String objectKey) {
		int dot = objectKey.lastIndexOf('.');
		if (dot < 0) {
			return Optional.empty();
		}
		String ext = objectKey.substring(dot + 1).toLowerCase(Locale.ROOT);
		return EXTENSION_BY_TYPE.entrySet().stream()
				.filter(e -> e.getValue().equals(ext))
				.map(Map.Entry::getKey)
				.findFirst();
	}

	public static String filenameOf(String objectKey) {
		return objectKey.substring(objectKey.lastIndexOf('/') + 1);
	}

	private static String prefix(Long userId) {
		return "scans/" + userId + "/";
	}
}

