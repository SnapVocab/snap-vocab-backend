package vn.ptit.snapvocab.quiz.service;

import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import vn.ptit.snapvocab.quiz.domain.Quiz;
import vn.ptit.snapvocab.quiz.domain.QuizMatchingTile;
import vn.ptit.snapvocab.quiz.domain.QuizOption;
import vn.ptit.snapvocab.quiz.domain.QuizQuestion;
import vn.ptit.snapvocab.quiz.domain.enumeration.QuizDirection;
import vn.ptit.snapvocab.quiz.domain.enumeration.QuizErrorCode;
import vn.ptit.snapvocab.quiz.service.QuizContentResolver.ItemContent;
import vn.ptit.snapvocab.quiz.exception.QuizException;

@Component
public class QuizGenerator {

	public static final Set<Integer> ALLOWED_COUNTS = Set.of(5, 10, 20);
	static final int MCQ_OPTIONS = 4;
	static final int PAIRS_PER_ROUND = 5;
	static final String BLANK = "_____";

	private final Random random;

	public QuizGenerator() {
		this(new SecureRandom());
	}

	QuizGenerator(Random random) {
		this.random = random;
	}

	public static String normalize(String text) {
		if (text == null) {
			return "";
		}
		return Normalizer.normalize(text, Normalizer.Form.NFC).trim().replaceAll("\\s+", " ")
				.toLowerCase(Locale.ROOT);
	}

	private record Pair(Long itemId, String word, String translation) {
		String prompt(QuizDirection direction) {
			return direction == QuizDirection.VI_EN ? translation : word;
		}

		String answer(QuizDirection direction) {
			return direction == QuizDirection.VI_EN ? word : translation;
		}
	}

	/** Include every valid answer, even for repeated words in different subtopics. */
	private static Map<String, Set<String>> answerIndex(List<Pair> pairs, QuizDirection direction) {
		Map<String, Set<String>> index = new HashMap<>();
		for (Pair pair : pairs) {
			index.computeIfAbsent(normalize(pair.prompt(direction)), k -> new HashSet<>())
					.add(normalize(pair.answer(direction)));
		}
		return index;
	}

	private List<Pair> pairs(List<ItemContent> items) {
		List<Pair> result = new ArrayList<>();
		for (ItemContent item : items) {
			if (normalize(item.targetWord()).isEmpty()) continue;
			for (String translation : item.nativeTranslations()) {
				if (!normalize(translation).isEmpty()) {
					result.add(new Pair(item.topicItemId(), item.targetWord(), translation));
				}
			}
		}
		Collections.shuffle(result, random);
		return result;
	}

	public void populateMcq(Quiz quiz, List<ItemContent> items, QuizDirection direction, int count) {
		List<Pair> pairs = pairs(items);
		Map<String, Set<String>> valid = answerIndex(pairs, direction);
		Map<String, String> labels = new LinkedHashMap<>();
		Set<String> words = new HashSet<>();
		for (Pair pair : pairs) {
			labels.putIfAbsent(normalize(pair.answer(direction)), pair.answer(direction));
			words.add(normalize(pair.word()));
		}
		requirePool(words.size(), count);
		if (labels.size() < MCQ_OPTIONS) {
			throw new QuizException(QuizErrorCode.NOT_ENOUGH_DISTINCT_ANSWERS,
					"MCQ needs at least " + MCQ_OPTIONS + " distinct answers",
					Map.of("requestedCount", count, "eligibleCount", words.size()));
		}

		// A reverse prompt shared by several words may need to be reassigned to a word
		// with fewer choices. Only consider prompts with three genuinely wrong alternatives.
		Map<String, List<Pair>> choices = new LinkedHashMap<>();
		for (Pair pair : pairs) {
			if (labels.size() - valid.get(normalize(pair.prompt(direction))).size() >= MCQ_OPTIONS - 1) {
				choices.computeIfAbsent(normalize(pair.word()), k -> new ArrayList<>()).add(pair);
			}
		}
		Map<String, Pair> selected = new LinkedHashMap<>();
		for (String word : shuffled(new ArrayList<>(choices.keySet()))) {
			assignPrompt(word, choices, selected, new HashSet<>(), direction);
			if (selected.size() == count) break;
		}
		requirePool(selected.size(), count);
		List<String> pool = new ArrayList<>(labels.values());
		int position = 1;
		for (Pair pair : selected.values()) {
			String prompt = pair.prompt(direction);
			String answer = pair.answer(direction);
			List<String> options = new ArrayList<>();
			options.add(answer);
			for (String candidate : shuffled(pool)) {
				if (!valid.get(normalize(prompt)).contains(normalize(candidate))) options.add(candidate);
				if (options.size() == MCQ_OPTIONS) break;
			}
			QuizQuestion question = QuizQuestion.builder().position(position++).topicItemId(pair.itemId())
					.prompt(prompt).correctAnswer(answer).build();
			Collections.shuffle(options, random);
			Set<String> keys = new HashSet<>();
			for (int i = 0; i < options.size(); i++) {
				String key = newKey("o", keys);
				if (options.get(i).equals(answer)) question.setCorrectOptionKey(key);
				question.addOption(QuizOption.builder().optionKey(key).label(options.get(i)).displayOrder(i + 1).build());
			}
			quiz.addQuestion(question);
		}
	}

	private static boolean assignPrompt(String word, Map<String, List<Pair>> choices, Map<String, Pair> selected,
			Set<String> visited, QuizDirection direction) {
		for (Pair pair : choices.get(word)) {
			String prompt = normalize(pair.prompt(direction));
			if (!visited.add(prompt)) continue;
			Pair previous = selected.get(prompt);
			if (previous == null || assignPrompt(normalize(previous.word()), choices, selected, visited, direction)) {
				selected.put(prompt, pair);
				return true;
			}
		}
		return false;
	}

	/**
	 * Tạo một câu cho mỗi từ. App đọc và ẩn prompt. Các lựa chọn gồm từ đúng và ba từ gần âm.
	 * Lấy ứng viên từ bộ hệ thống và topic hiện tại. Giữ nghĩa để hiện sau khi trả lời.
	 */
	public void populateListening(Quiz quiz, List<ItemContent> items, Collection<String> wordPool, int count) {
		List<ItemContent> eligible = items.stream()
				.filter(i -> i.targetWord() != null && !i.nativeTranslations().isEmpty())
				.toList();
		requirePool(eligible.size(), count);
		List<String> pool = new ArrayList<>(wordPool);
		eligible.forEach(i -> pool.add(i.targetWord()));
		Set<String> topicWords = SoundAlike.lower(eligible.stream().map(ItemContent::targetWord).toList());

		Set<String> usedWords = new HashSet<>();
		int position = 1;
		for (ItemContent item : shuffled(eligible)) {
			if (position > count) {
				break;
			}
			String word = item.targetWord().trim();
			if (!usedWords.add(normalize(word))) {
				continue;
			}
			List<String> distractors = SoundAlike.distractors(word, pool, topicWords, MCQ_OPTIONS - 1, random);
			if (distractors.size() < MCQ_OPTIONS - 1) {
				continue;
			}
			QuizQuestion question = QuizQuestion.builder()
					.position(position++)
					.topicItemId(item.topicItemId())
					.prompt(word)
					.correctAnswer(word)
					.meaning(String.join("; ", item.nativeTranslations()))
					.build();
			List<String> labels = new ArrayList<>(distractors);
			labels.add(word);
			Collections.shuffle(labels, random);
			Set<String> keys = new HashSet<>();
			for (int order = 0; order < labels.size(); order++) {
				String key = newKey("o", keys);
				if (labels.get(order).equals(word) && question.getCorrectOptionKey() == null) {
					question.setCorrectOptionKey(key);
				}
				question.addOption(QuizOption.builder().optionKey(key).label(labels.get(order))
						.displayOrder(order + 1).build());
			}
			quiz.addQuestion(question);
		}
		requirePool(position - 1, count);
	}

	// Every word needs at least one translation that belongs only to it within this round.
	private static List<Pair> uniquePairs(List<String> words, Map<String, List<Pair>> choices,
			Map<String, Set<String>> meanings) {
		List<Pair> result = new ArrayList<>();
		for (String word : words) {
			Pair candidate = choices.get(word).stream().filter(pair -> words.stream()
					.noneMatch(other -> !word.equals(other) && meanings.get(other).contains(normalize(pair.translation()))))
					.findFirst().orElse(null);
			if (candidate == null) return List.of();
			result.add(candidate);
		}
		return result;
	}

	private List<Pair> matchingPairs(List<ItemContent> items, int count) {
		List<Pair> pairs = pairs(items);
		Map<String, Set<String>> meanings = answerIndex(pairs, QuizDirection.EN_VI);
		Map<String, List<Pair>> choices = new LinkedHashMap<>();
		for (Pair pair : pairs) choices.computeIfAbsent(normalize(pair.word()), k -> new ArrayList<>()).add(pair);
		requirePool(choices.size(), count);
		List<String> pool = new ArrayList<>(choices.keySet());
		List<Pair> best = List.of();
		// Retry a different round partition when two words share their only translation.
		for (int attempt = 0; attempt < 12; attempt++) {
			List<Pair> selected = new ArrayList<>();
			List<String> remaining = shuffled(pool);
			while (selected.size() < count) {
				List<String> round = new ArrayList<>();
				int size = Math.min(PAIRS_PER_ROUND, count - selected.size());
				for (String word : remaining) {
					round.add(word);
					if (uniquePairs(round, choices, meanings).isEmpty()) round.remove(round.size() - 1);
					if (round.size() == size) break;
				}
				selected.addAll(uniquePairs(round, choices, meanings));
				if (round.size() < size) break;
				remaining.removeAll(round);
			}
			if (selected.size() == count) return selected;
			if (selected.size() > best.size()) best = selected;
			if (count <= PAIRS_PER_ROUND && pool.size() == count) break;
		}
		requirePool(best.size(), count);
		return best;
	}

	public void populateMatching(Quiz quiz, List<ItemContent> items, QuizDirection direction, int count) {
		List<Pair> selected = matchingPairs(items, count);

		Set<String> keys = new HashSet<>();
		for (int start = 0, position = 1; start < count; start += PAIRS_PER_ROUND) {
			int roundNo = start / PAIRS_PER_ROUND + 1;
			List<Pair> round = selected.subList(start, Math.min(start + PAIRS_PER_ROUND, count));
			List<Integer> leftOrder = shuffledOrder(round.size());
			List<Integer> rightOrder = shuffledOrder(round.size());
			for (int i = 0; i < round.size(); i++) {
				Pair item = round.get(i);
				String rightKey = newKey("r", keys);
				quiz.addQuestion(QuizQuestion.builder()
						.position(position++)
						.roundNo(roundNo)
						.topicItemId(item.itemId())
						.prompt(item.prompt(direction))
						.correctAnswer(item.answer(direction))
						.leftKey(newKey("l", keys))
						.leftDisplayOrder(leftOrder.get(i))
						.correctRightKey(rightKey)
						.build());
				quiz.addTile(QuizMatchingTile.builder()
						.roundNo(roundNo)
						.tileKey(rightKey)
						.label(item.answer(direction))
						.displayOrder(rightOrder.get(i))
						.build());
			}
		}
	}

	public void populateFillBlank(Quiz quiz, List<ItemContent> items, int count) {
		Map<String, Set<String>> meanings = new HashMap<>();
		List<ItemContent> eligible = new ArrayList<>();
		for (ItemContent item : items) {
			for (String meaning : item.nativeTranslations()) {
				meanings.computeIfAbsent(normalize(item.targetWord()), k -> new HashSet<>()).add(normalize(meaning));
			}
			if (item.targetWord() != null && item.exampleSentences().stream()
					.anyMatch(s -> occurrence(item.targetWord()).matcher(s).find())) {
				eligible.add(item);
			}
		}
		requirePool(eligible.size(), count);

		Set<String> usedTargets = new HashSet<>();
		int position = 1;
		for (ItemContent item : shuffled(eligible)) {
			if (position > count) {
				break;
			}
			if (!usedTargets.add(normalize(item.targetWord()))) {
				continue;
			}
			Pattern pattern = occurrence(item.targetWord());
			List<String> candidates = item.exampleSentences().stream()
					.filter(s -> pattern.matcher(s).find())
					.toList();
			String sentence = candidates.get(random.nextInt(candidates.size()));
			quiz.addQuestion(QuizQuestion.builder()
					.position(position++)
					.topicItemId(item.topicItemId())
					.prompt(pattern.matcher(sentence).replaceAll(Matcher.quoteReplacement(BLANK)))
					.correctAnswer(item.targetWord())
					.meaning(item.nativeTranslations().size() == 1 && meanings.get(normalize(item.targetWord())).size() == 1
							? item.nativeTranslations().get(0) : null)
					.build());
		}
		requirePool(position - 1, count);
	}

	static Pattern occurrence(String targetWord) {
		return Pattern.compile("(?<![\\p{L}\\p{N}_])" + Pattern.quote(targetWord.trim()) + "(?![\\p{L}\\p{N}_])",
				Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
	}

	private static void requirePool(int eligible, int requested) {
		if (eligible < requested) {
			throw new QuizException(QuizErrorCode.QUIZ_INSUFFICIENT_ELIGIBLE_ITEMS,
					"Only " + eligible + " eligible items for " + requested + " requested",
					Map.of("requestedCount", requested, "eligibleCount", eligible));
		}
	}

	private <T> List<T> shuffled(List<T> source) {
		List<T> copy = new ArrayList<>(source);
		Collections.shuffle(copy, random);
		return copy;
	}

	private List<Integer> shuffledOrder(int size) {
		List<Integer> order = new ArrayList<>();
		for (int i = 1; i <= size; i++) {
			order.add(i);
		}
		Collections.shuffle(order, random);
		return order;
	}

	private String newKey(String prefix, Set<String> used) {
		byte[] bytes = new byte[8];
		String key;
		do {
			random.nextBytes(bytes);
			key = prefix + "-" + HexFormat.of().formatHex(bytes);
		} while (!used.add(key));
		return key;
	}
}

