package vn.ptit.snapvocab.dictionary.service;

import jakarta.validation.Valid;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;
import vn.ptit.snapvocab.dictionary.domain.Word;
import vn.ptit.snapvocab.common.dto.Meta;
import vn.ptit.snapvocab.common.dto.PaginationObject;
import vn.ptit.snapvocab.dictionary.domain.dto.BatchLookupRequest;
import vn.ptit.snapvocab.dictionary.domain.dto.LookupResultDTO;
import vn.ptit.snapvocab.dictionary.domain.dto.MyWordDTO;
import vn.ptit.snapvocab.dictionary.domain.dto.WordSuggestDTO;
import vn.ptit.snapvocab.dictionary.domain.mapper.LookupResultMapper;
import vn.ptit.snapvocab.dictionary.repository.WordRepository;
import vn.ptit.snapvocab.dictionary.repository.UserWordRepository;
import vn.ptit.snapvocab.user.service.UserService;
import vn.ptit.snapvocab.vocab.domain.enumeration.CollectionType;
import vn.ptit.snapvocab.vocab.domain.enumeration.SemanticRole;
import vn.ptit.snapvocab.vocab.repository.TopicItemAttributeValueRepository;
import vn.ptit.snapvocab.common.exception.ResourceNotFoundException;

/** Tra từ điển tiếng Anh, gợi ý theo tiền tố và quản lý danh sách Từ của tôi. */
@Service
@Transactional
@RequiredArgsConstructor
@Slf4j
public class WordService {

	private final WordRepository wordRepository;
	private final LookupResultMapper lookupResultMapper;
	private final UserWordRepository userWordRepository;
	private final UserService userService;
	private final TopicItemAttributeValueRepository topicItemAttributeValueRepository;

	/** Tra mục từ theo chữ tiếng Anh rồi gắn trạng thái đã lưu của người đang đăng nhập. */
	public LookupResultDTO getWordByEnglish(String englishWord) {
		// Tra mục từ tiếng Anh đang khả dụng rồi bổ sung inMyVocabulary theo danh sách đã lưu của user.
		log.info("Fetching word by english text: {}", englishWord);
		Word word = wordRepository.findByWordAndLangCodeEn(englishWord)
				.orElseThrow(() -> new ResourceNotFoundException("Word not found: " + englishWord));
		return convertToLookupResult(word);
	}

	/** Tra nhiều mục từ theo lô. Các từ không tìm thấy không xuất hiện trong kết quả. */
	public List<LookupResultDTO> getWordsByEnglish(BatchLookupRequest batchLookupRequest) {
		// Tra cả nhóm từ và tập ID đã lưu theo lô để dùng cho màn hình kết quả scan.
		List<Word> words = wordRepository.findWordsByLangCodeEn(batchLookupRequest.words());
		if (words.isEmpty()) {
			return List.of();
		}
		Long userId = currentUserId();
		Set<Long> savedIds = userWordRepository.findSavedWordIds(userId,
				words.stream().map(Word::getId).toList());
		return words.stream()
				.map(word -> {
					LookupResultDTO result = lookupResultMapper.toLookupResult(word);
					result.setInMyVocabulary(savedIds.contains(word.getId()));
					return result;
				})
				.toList();
	}

	private LookupResultDTO convertToLookupResult(Word word) {
		LookupResultDTO result = lookupResultMapper.toLookupResult(word);
		result.setInMyVocabulary(userWordRepository.existsByUser_IdAndWord_Id(currentUserId(), word.getId()));
		return result;
	}

	/** Tìm các mục từ bắt đầu bằng chuỗi user đang gõ và trả kết quả theo trang. */
	public PaginationObject<List<WordSuggestDTO>> getSuggestions(@Valid String q, Pageable pageable) {
		Page<WordSuggestDTO> wordSuggestDTOPage = wordRepository.findWordSuggestByLangCodeEn(q,
				pageable);
		PaginationObject<List<WordSuggestDTO>> paginationObject = new PaginationObject<>();
		Meta meta = Meta.builder()
				.size((long) pageable.getPageSize())
				.page((long) pageable.getPageNumber())
				.total(wordSuggestDTOPage.getTotalElements())
				.pages((long) wordSuggestDTOPage.getTotalPages())
				.build();
		paginationObject.setMeta(meta);
		paginationObject.setData(wordSuggestDTOPage.getContent());
		return paginationObject;
	}

	/** Đọc mục từ theo ID và bổ sung trạng thái lưu của user. */
	public LookupResultDTO getWordById(Long id) {
		return wordRepository.findWordById(id)
				.map(this::convertToLookupResult)
				.orElseThrow(() -> new ResourceNotFoundException("Word not found: " + id));
	}

	/** Lưu một mục từ còn khả dụng vào danh sách cá nhân. */
	public void addMyWord(Long wordId) {
		Long userId = currentUserId();
		// Chỉ cho lưu mục từ còn khả dụng. Danh sách Từ của tôi vẫn hiển thị từ đã lưu trước khi admin xóa mềm.
		if (wordRepository.findById(wordId).filter(word -> word.getDeletedAt() == null).isEmpty()) {
			throw new ResourceNotFoundException("Word not found: " + wordId);
		}
		userWordRepository.addWord(userId, wordId);
	}

	/** Xóa liên kết giữa user hiện tại và mục từ đã lưu. */
	public void removeMyWord(Long wordId) {
		userWordRepository.removeWord(currentUserId(), wordId);
	}

	static final String MEANING_LANG = "vi";

	/**
	 * Lấy Từ của tôi theo thứ tự mới lưu trước. Mỗi trang ghép nghĩa tiếng Việt và các topic đã chứa từ bằng truy vấn theo lô.
	 */
	@Transactional(readOnly = true)
	public PaginationObject<List<MyWordDTO>> getMyWords(Pageable pageable) {
		Long userId = currentUserId();
		Page<WordSuggestDTO> page = userWordRepository.findMyWords(userId, pageable);
		List<WordSuggestDTO> words = page.getContent();
		Map<Long, String> meanings = meanings(words.stream().map(WordSuggestDTO::getId).toList());
		Map<String, List<MyWordDTO.Topic>> topics = topicsHolding(userId, words);

		PaginationObject<List<MyWordDTO>> result = new PaginationObject<>();
		result.setData(words.stream()
				.map(word -> new MyWordDTO(word.getId(), word.getWord(), meanings.get(word.getId()),
						topics.getOrDefault(normalize(word.getWord()), List.of())))
				.toList());
		result.setMeta(Meta.builder()
				.size((long) pageable.getPageSize())
				.page((long) pageable.getPageNumber())
				.total(page.getTotalElements())
				.pages((long) page.getTotalPages()).build());
		return result;
	}

	/** Lấy bản dịch tiếng Việt đầu tiên có nội dung. Nếu thiếu, lấy định nghĩa tiếng Việt. */
	private Map<Long, String> meanings(List<Long> wordIds) {
		Map<Long, String> meanings = new HashMap<>();
		if (wordIds.isEmpty()) {
			return meanings;
		}
		for (Object[] row : wordRepository.findTranslations(wordIds, MEANING_LANG)) {
			putFirstNonBlank(meanings, (Long) row[0], (String) row[1]);
		}
		List<Long> missing = wordIds.stream().filter(id -> !meanings.containsKey(id)).toList();
		if (!missing.isEmpty()) {
			for (Object[] row : wordRepository.findDefinitions(missing, MEANING_LANG)) {
				putFirstNonBlank(meanings, (Long) row[0], (String) row[1]);
			}
		}
		return meanings;
	}

	private static void putFirstNonBlank(Map<Long, String> map, Long key, String value) {
		if (value != null && !value.isBlank()) {
			map.putIfAbsent(key, value.trim());
		}
	}

	private Map<String, List<MyWordDTO.Topic>> topicsHolding(Long userId, List<WordSuggestDTO> words) {
		List<String> keys = words.stream().map(word -> normalize(word.getWord())).filter(key -> !key.isEmpty())
				.distinct().toList();
		Map<String, List<MyWordDTO.Topic>> byWord = new HashMap<>();
		if (keys.isEmpty()) {
			return byWord;
		}
		for (Object[] row : topicItemAttributeValueRepository.findOwnTopicsContaining(userId, CollectionType.USER,
				SemanticRole.TARGET_WORD, keys)) {
			byWord.computeIfAbsent((String) row[0], k -> new ArrayList<>())
					.add(new MyWordDTO.Topic((Long) row[1], (String) row[2], (Long) row[3], (String) row[4]));
		}
		return byWord;
	}

	private static String normalize(String word) {
		return word == null ? "" : word.trim().toLowerCase(Locale.ROOT);
	}

	private Long currentUserId() {
		return userService.getCurrentUserId()
				.orElseThrow(() -> new AccessDeniedException("Authentication required for personal vocabulary"));
	}
}

