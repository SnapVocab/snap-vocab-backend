package vn.ptit.snapvocab.share.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RedissonClient;
import vn.ptit.snapvocab.share.domain.CollectionImport;
import vn.ptit.snapvocab.share.domain.CollectionShare;
import vn.ptit.snapvocab.share.dto.SharePreviewDTO;
import vn.ptit.snapvocab.share.dto.ShareStatusDTO;
import vn.ptit.snapvocab.share.exception.ShareErrorCode;
import vn.ptit.snapvocab.share.exception.ShareException;
import vn.ptit.snapvocab.share.repository.CollectionImportRepository;
import vn.ptit.snapvocab.share.repository.CollectionShareRepository;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.vocab.domain.Collection;
import vn.ptit.snapvocab.vocab.domain.Topic;
import vn.ptit.snapvocab.vocab.domain.enumeration.CollectionType;
import vn.ptit.snapvocab.vocab.repository.CollectionRepository;
import vn.ptit.snapvocab.vocab.repository.TopicItemRepository;
import vn.ptit.snapvocab.vocab.repository.TopicRepository;
import vn.ptit.snapvocab.vocab.service.CollectionService;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CollectionShareServiceTest {

	private static final Long OWNER = 1L;
	private static final Long LEARNER = 2L;
	private static final String MESSAGE = "SV-K7QM-4XPA · bộ từ \"Kitchen\" của Trọng\n"
			+ "Nhập mã trong app SnapVocab để học cùng nhé!";

	@Mock
	private CollectionShareRepository shareRepository;
	@Mock
	private CollectionImportRepository importRepository;
	@Mock
	private CollectionRepository collectionRepository;
	@Mock
	private TopicRepository topicRepository;
	@Mock
	private TopicItemRepository topicItemRepository;
	@Mock
	private UserRepository userRepository;
	@Mock
	private CollectionCopier copier;
	@Mock
	private CollectionService collectionService;
	@Mock
	private RedissonClient redissonClient;
	@Mock
	private RAtomicLong misses;

	private CollectionShareService service;
	private final User owner = User.builder().id(OWNER).firstName("Trọng").lastName("Hoàng")
			.email("owner@example.com").password("x").build();
	private final User learner = User.builder().id(LEARNER).firstName("An").password("x").build();
	private final Collection kitchen = Collection.builder().id(10L).name("Kitchen").type(CollectionType.USER)
			.owner(owner).build();
	private CollectionShare share;

	@BeforeEach
	void setUp() {
		service = new CollectionShareService(shareRepository, importRepository, collectionRepository, topicRepository,
				topicItemRepository, userRepository, copier, collectionService, redissonClient,
				Clock.fixed(Instant.parse("2026-11-29T03:00:00Z"), ZoneOffset.UTC));
		share = new CollectionShare();
		share.setId(7L);
		share.setCollection(kitchen);
		share.setCode("K7QM4XPA");
		share.setIncludeImages(true);

		when(redissonClient.getAtomicLong(anyString())).thenReturn(misses);
		when(misses.get()).thenReturn(0L);
		when(collectionRepository.findById(10L)).thenReturn(Optional.of(kitchen));
		when(shareRepository.findActiveByCode("K7QM4XPA")).thenReturn(Optional.of(share));
		when(shareRepository.findForUpdate(7L)).thenReturn(Optional.of(share));
		when(shareRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
		when(topicRepository.findByCollectionId(10L)).thenReturn(List.of(Topic.builder().id(100L).build(),
				Topic.builder().id(101L).build()));
		when(topicItemRepository.countByTopicIdIn(anyList())).thenReturn(42L);
		when(importRepository.findByUserIdAndSourceCollectionIdOrderByIdDesc(any(), any())).thenReturn(List.of());
		when(userRepository.findById(LEARNER)).thenReturn(Optional.of(learner));
		when(userRepository.getReferenceById(LEARNER)).thenReturn(learner);
	}

	private static ShareErrorCode codeOf(Runnable action) {
		try {
			action.run();
		} catch (ShareException e) {
			return e.getCode();
		}
		return null;
	}

	// ------------------------------------------------------------------ owner

	@Test
	void turningSharingOnGivesACodeAndAgainKeepsIt() {
		when(shareRepository.findFirstByCollectionIdAndActiveTrue(10L)).thenReturn(Optional.empty());
		ShareStatusDTO first = service.enable(OWNER, 10L, false);
		assertThat(first.active()).isTrue();
		assertThat(first.code()).matches("SV-[" + ShareCodes.ALPHABET + "]{4}-[" + ShareCodes.ALPHABET + "]{4}");
		assertThat(first.includeImages()).isFalse();

		when(shareRepository.findFirstByCollectionIdAndActiveTrue(10L)).thenReturn(Optional.of(share));
		ShareStatusDTO again = service.enable(OWNER, 10L, false);
		assertThat(again.code()).isEqualTo("SV-K7QM-4XPA");
		assertThat(again.includeImages()).isFalse();
	}

	@Test
	void turningSharingOffKillsTheCodeAndOnAgainMakesANewOne() {
		when(shareRepository.findFirstByCollectionIdAndActiveTrue(10L)).thenReturn(Optional.of(share));
		service.disable(OWNER, 10L);
		assertThat(share.isActive()).isFalse();
		assertThat(share.getRevokedAt()).isEqualTo(Instant.parse("2026-11-29T03:00:00Z"));

		when(shareRepository.findFirstByCollectionIdAndActiveTrue(10L)).thenReturn(Optional.empty());
		ArgumentCaptor<CollectionShare> saved = ArgumentCaptor.forClass(CollectionShare.class);
		service.enable(OWNER, 10L, true);
		verify(shareRepository).save(saved.capture());
		assertThat(saved.getValue()).isNotSameAs(share);
		assertThat(saved.getValue().isActive()).isTrue();
		assertThat(saved.getValue().getCode()).isNotEqualTo("K7QM4XPA");
	}

	@Test
	void onlyTheOwnerCanShareAndNeverASystemCollection() {
		assertThat(codeOf(() -> service.enable(LEARNER, 10L, true)))
				.isEqualTo(ShareErrorCode.COLLECTION_NOT_SHAREABLE);
		Collection system = Collection.builder().id(11L).name("Vocabulary").type(CollectionType.SYSTEM).build();
		when(collectionRepository.findById(11L)).thenReturn(Optional.of(system));
		assertThat(codeOf(() -> service.enable(OWNER, 11L, true)))
				.isEqualTo(ShareErrorCode.COLLECTION_NOT_SHAREABLE);
	}

	@Test
	void statusIsOffWhenThereIsNoActiveCode() {
		when(shareRepository.findFirstByCollectionIdAndActiveTrue(10L)).thenReturn(Optional.empty());
		assertThat(service.status(OWNER, 10L)).isEqualTo(ShareStatusDTO.off());
	}

	// ------------------------------------------------------------------ learner

	@Test
	void previewReadsThePastedMessageAndShowsOnlyTheOwnersFirstName() {
		SharePreviewDTO preview = service.preview(LEARNER, MESSAGE);

		assertThat(preview.code()).isEqualTo("SV-K7QM-4XPA");
		assertThat(preview.collectionName()).isEqualTo("Kitchen");
		assertThat(preview.ownerName()).isEqualTo("Trọng");
		assertThat(preview.topicCount()).isEqualTo(2);
		assertThat(preview.cardCount()).isEqualTo(42);
		assertThat(preview.includeImages()).isTrue();
		assertThat(preview.ownCollection()).isFalse();
		assertThat(preview.importedCollectionId()).isNull();
	}

	@Test
	void importingCopiesWithTheOwnersImageChoiceAndRecordsIt() {
		Collection copy = Collection.builder().id(55L).name("Kitchen").owner(learner).build();
		when(copier.copy(kitchen, learner, true)).thenReturn(new CollectionCopier.Result(copy, 2, 42));

		var result = service.importShare(LEARNER, "sv k7qm 4xpa");

		assertThat(result.collectionId()).isEqualTo(55L);
		assertThat(result.cardCount()).isEqualTo(42);
		ArgumentCaptor<CollectionImport> record = ArgumentCaptor.forClass(CollectionImport.class);
		verify(importRepository).save(record.capture());
		assertThat(record.getValue().getSourceCollectionId()).isEqualTo(10L);
		assertThat(record.getValue().getImportedCollectionId()).isEqualTo(55L);
		verify(shareRepository).incrementImportCount(7L);
		verify(collectionService).evictUserCollectionsCache(LEARNER);
	}

	@Test
	void theOwnerCannotImportTheirOwnCollection() {
		assertThat(codeOf(() -> service.importShare(OWNER, MESSAGE))).isEqualTo(ShareErrorCode.SHARE_OWN_COLLECTION);
		verify(copier, never()).copy(any(), any(), eq(true));
	}

	@Test
	void aLearnerWhoStillHasACopyIsSentToIt() {
		CollectionImport earlier = new CollectionImport();
		earlier.setImportedCollectionId(55L);
		when(importRepository.findByUserIdAndSourceCollectionIdOrderByIdDesc(LEARNER, 10L))
				.thenReturn(List.of(earlier));
		when(collectionRepository.existsById(55L)).thenReturn(true);

		assertThatThrownBy(() -> service.importShare(LEARNER, MESSAGE))
				.isInstanceOfSatisfying(ShareException.class, e -> {
					assertThat(e.getCode()).isEqualTo(ShareErrorCode.SHARE_ALREADY_IMPORTED);
					assertThat(e.getDetails()).isEqualTo(Map.of("collectionId", 55L));
				});
		assertThat(service.preview(LEARNER, MESSAGE).importedCollectionId()).isEqualTo(55L);
	}

	@Test
	void aLearnerWhoDeletedTheirCopyCanImportAgain() {
		CollectionImport earlier = new CollectionImport();
		earlier.setImportedCollectionId(55L);
		when(importRepository.findByUserIdAndSourceCollectionIdOrderByIdDesc(LEARNER, 10L))
				.thenReturn(List.of(earlier));
		when(collectionRepository.existsById(55L)).thenReturn(false);
		Collection copy = Collection.builder().id(56L).name("Kitchen").owner(learner).build();
		when(copier.copy(kitchen, learner, true)).thenReturn(new CollectionCopier.Result(copy, 2, 42));

		assertThat(service.importShare(LEARNER, MESSAGE).collectionId()).isEqualTo(56L);
	}

	@Test
	void aCollectionTooBigToCopyIsRefused() {
		when(topicItemRepository.countByTopicIdIn(anyList())).thenReturn(CollectionShareService.MAX_CARDS + 1L);
		assertThat(codeOf(() -> service.importShare(LEARNER, MESSAGE))).isEqualTo(ShareErrorCode.SHARE_TOO_LARGE);
	}

	@Test
	void unknownCodesCountTowardsTheHourlyLimit() {
		when(shareRepository.findActiveByCode("ABCDEFGH")).thenReturn(Optional.empty());
		assertThat(codeOf(() -> service.preview(LEARNER, "SV-ABCD-EFGH"))).isEqualTo(ShareErrorCode.SHARE_NOT_FOUND);
		assertThat(codeOf(() -> service.preview(LEARNER, "xin chào"))).isEqualTo(ShareErrorCode.SHARE_CODE_INVALID);
		verify(misses, org.mockito.Mockito.times(2)).incrementAndGet();
	}

	@Test
	void lookupsStopOnceTheLimitIsReached() {
		when(misses.get()).thenReturn((long) CollectionShareService.MAX_FAILED_LOOKUPS_PER_HOUR);
		assertThat(codeOf(() -> service.preview(LEARNER, MESSAGE))).isEqualTo(ShareErrorCode.SHARE_TOO_MANY_ATTEMPTS);
		verify(shareRepository, never()).findActiveByCode(anyString());
	}

	@Test
	void ownerNameFallsBackToTheLastNameAndNeverToTheEmail() {
		assertThat(CollectionShareService.ownerName(User.builder().firstName(" ").lastName("Hoàng")
				.email("a@b.c").password("x").build())).isEqualTo("Hoàng");
		assertThat(CollectionShareService.ownerName(User.builder().firstName("").email("a@b.c").password("x").build()))
				.isNull();
	}
}
