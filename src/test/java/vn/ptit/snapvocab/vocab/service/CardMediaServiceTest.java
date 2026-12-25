package vn.ptit.snapvocab.vocab.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import vn.ptit.snapvocab.common.exception.BadRequestAlertException;
import vn.ptit.snapvocab.security.SecurityUtils;
import vn.ptit.snapvocab.storage.domain.dto.PresignedUploadResponse;
import vn.ptit.snapvocab.storage.service.StorageService;
import vn.ptit.snapvocab.vocab.domain.enumeration.DataType;
import vn.ptit.snapvocab.vocab.repository.TopicItemAttributeValueRepository;

class CardMediaServiceTest {
	private final StorageService storage = mock(StorageService.class);
	private final TopicItemAttributeValueRepository values = mock(TopicItemAttributeValueRepository.class);
	private final CardMediaService service = new CardMediaService(storage, values);

	@Test
	void validatesUploadAndReadAccess() {
		try (var security = mockStatic(SecurityUtils.class)) {
			security.when(SecurityUtils::getCurrentUserId).thenReturn(Optional.of(42L));
			when(storage.createUploadUrl(anyString(), anyString())).thenAnswer(call ->
					new PresignedUploadResponse("put", call.getArgument(0), call.getArgument(1), 300L));
			var audio = service.upload(DataType.AUDIO, "voice.MP3", 250);
			String key = audio.getObjectName();
			assertTrue(key.startsWith("cards/42/audio/"));
			assertEquals("audio/mpeg", audio.getContentType());
			assertEquals("image/png", service.upload(DataType.IMAGE, "a.png", 120).getContentType());
			assertThrows(BadRequestAlertException.class, () -> service.validate(DataType.AUDIO, key));
			when(storage.sizeOf(key)).thenReturn(Optional.of(250L));
			service.validate(DataType.AUDIO, key);
			assertThrows(BadRequestAlertException.class, () -> service.validate(DataType.IMAGE, key));
			when(storage.createDownloadUrl(key)).thenReturn("get");
			assertEquals("get", service.download(key));
			security.when(SecurityUtils::getCurrentUserId).thenReturn(Optional.of(43L));
			assertThrows(AccessDeniedException.class, () -> service.download(key));
			when(values.canReadCardMedia(43L, key)).thenReturn(true);
			assertEquals("get", service.download(key));
		}
	}

	@Test
	void rejectsInvalidInputBeforeSigning() {
		assertThrows(BadRequestAlertException.class, () -> service.download("cards/42/../private"));
		assertThrows(BadRequestAlertException.class, () -> service.upload(DataType.AUDIO, "pic.jpg", 10));
		assertThrows(BadRequestAlertException.class, () -> service.upload(DataType.IMAGE, "pic.jpg", 10485761));
		verifyNoInteractions(storage);
	}
}
