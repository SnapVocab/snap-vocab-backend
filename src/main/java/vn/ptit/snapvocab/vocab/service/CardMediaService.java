package vn.ptit.snapvocab.vocab.service;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import vn.ptit.snapvocab.common.exception.BadRequestAlertException;
import vn.ptit.snapvocab.security.SecurityUtils;
import vn.ptit.snapvocab.storage.domain.dto.PresignedUploadResponse;
import vn.ptit.snapvocab.storage.service.StorageService;
import vn.ptit.snapvocab.vocab.domain.enumeration.DataType;
import vn.ptit.snapvocab.vocab.repository.TopicItemAttributeValueRepository;

@Service
@RequiredArgsConstructor
public class CardMediaService {
	private static final long MAX_BYTES = 10 * 1024 * 1024;
	private static final Pattern KEY = Pattern.compile(
			"cards/([0-9]+)/(image|audio)/([0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12})[.]([a-z0-9]+)");
	private static final Map<String, String> TYPES = Map.of(
			"jpg", "image/jpeg", "jpeg", "image/jpeg", "png", "image/png", "webp", "image/webp",
			"gif", "image/gif", "mp3", "audio/mpeg", "wav", "audio/wav", "m4a", "audio/mp4",
			"aac", "audio/aac", "ogg", "audio/ogg");

	private final StorageService storage;
	private final TopicItemAttributeValueRepository values;

	public PresignedUploadResponse upload(DataType type, String fileName, long size) {
		if (fileName == null || !fileName.contains(".") || size <= 0 || size > MAX_BYTES) {
			throw new BadRequestAlertException("Invalid card file or size");
		}
		String ext = fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
		String mime = TYPES.get(ext);
		if (mime == null || type == null || !mime.startsWith(type.name().toLowerCase(Locale.ROOT) + "/")) {
			throw new BadRequestAlertException("Unsupported card file type");
		}
		String key = "cards/" + userId() + "/" + mime.split("/")[0] + "/" + UUID.randomUUID() + "." + ext;
		return storage.createUploadUrl(key, mime);
	}

	public String download(String key) {
		checkAccess(key, null);
		return storage.createDownloadUrl(key);
	}

	public void validate(DataType type, String key) {
		checkAccess(key, type);
		long size = storage.sizeOf(key).orElse(0L);
		if (size <= 0 || size > MAX_BYTES) {
			throw new BadRequestAlertException("Missing or invalid card file");
		}
	}

	private void checkAccess(String key, DataType type) {
		if (key == null) {
			throw new BadRequestAlertException("Missing card media key");
		}
		var match = KEY.matcher(key);
		if (!match.matches() || !TYPES.getOrDefault(match.group(4), "").startsWith(match.group(2) + "/")
				|| (type != null && !type.name().equalsIgnoreCase(match.group(2)))) {
			throw new BadRequestAlertException("Invalid card media key");
		}
		Long user = userId();
		// A copied collection may still refer to media uploaded by its original owner.
		if (!user.toString().equals(match.group(1)) && !values.canReadCardMedia(user, key)) {
			throw new AccessDeniedException("Cannot access this card file");
		}
	}

	private Long userId() {
		return SecurityUtils.getCurrentUserId().orElseThrow(() -> new AccessDeniedException("Login required"));
	}
}
