package vn.ptit.snapvocab.vocab.controller;

import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.ptit.snapvocab.storage.domain.dto.PresignedUploadResponse;
import vn.ptit.snapvocab.vocab.domain.enumeration.DataType;
import vn.ptit.snapvocab.vocab.service.CardMediaService;

@RestController
@RequestMapping("/api/storage/cards")
@RequiredArgsConstructor
public class CardMediaController {
	private final CardMediaService media;

	public record Upload(DataType type, String fileName, long size) {}
	public record Download(String objectKey) {}

	@PostMapping("/upload-url")
	public PresignedUploadResponse upload(@RequestBody Upload request) {
		return media.upload(request.type(), request.fileName(), request.size());
	}

	@PostMapping("/download-url")
	public Map<String, String> download(@RequestBody Download request) {
		return Map.of("url", media.download(request.objectKey()));
	}
}
