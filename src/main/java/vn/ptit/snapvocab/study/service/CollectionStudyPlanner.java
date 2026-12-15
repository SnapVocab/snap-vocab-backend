package vn.ptit.snapvocab.study.service;

import java.time.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.ptit.snapvocab.study.domain.dto.CollectionStudyOverviewDTO;
import vn.ptit.snapvocab.study.domain.dto.StudyCountsDTO;
import vn.ptit.snapvocab.study.repository.CollectionStudySettingsRepository;
import vn.ptit.snapvocab.study.repository.StudyDailyCardRepository;
import vn.ptit.snapvocab.study.repository.StudyQueueRepository;
import vn.ptit.snapvocab.vocab.domain.Topic;
import vn.ptit.snapvocab.vocab.domain.enumeration.CardState;
import vn.ptit.snapvocab.vocab.domain.enumeration.CollectionType;
import vn.ptit.snapvocab.vocab.repository.CollectionRepository;
import vn.ptit.snapvocab.vocab.repository.TopicRepository;

/**
 * Tính số thẻ có thể học và hạn mức còn lại của từng bộ từ trong ngày học.
 * Màn Trang chủ và chi tiết bộ từ dùng số liệu để hiển thị, còn hàng đợi và bước chấm thẻ
 * dùng hạn mức để quyết định có thể học thêm hay không.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CollectionStudyPlanner {
    public static final ZoneId STUDY_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    public static final List<CardState> LEARNING_STATES = List.of(CardState.LEARNING, CardState.RELEARNING);
    public static final List<CardState> DUE_STATES = List.of(CardState.NEW, CardState.LEARNING, CardState.REVIEW, CardState.RELEARNING);
    private final StudyQueueRepository queueRepository;
    private final StudyDailyCardRepository dailyCardRepository;
    private final CollectionStudySettingsRepository settingsRepository;
    private final CollectionStudySettingsService settingsService;
    private final CollectionRepository collectionRepository;
    private final TopicRepository topicRepository;

    /**
     * Số thẻ trong một phạm vi trước khi áp dụng hạn mức.
     *
     * @param fresh số mục từ chưa có lịch học của user trong các topic đang hiển thị
     * @param reviews số thẻ đủ điều kiện ôn theo hạn mức hôm nay
     * @param learning số thẻ đang học hoặc học lại đã chấm hôm nay và đã đến giờ hẹn
     * @param words số mục từ đang hiển thị hoặc đã có lịch học
     * @param introduced số mục từ có lịch học được tạo trong ngày
     */
    public record Totals(long fresh, long reviews, long learning, long words, long introduced) {
        static final Totals EMPTY = new Totals(0, 0, 0, 0, 0);

        /** Cộng số liệu của hai phạm vi, ví dụ topic cha và một nhánh con. */
        Totals plus(Totals other) {
            return new Totals(fresh + other.fresh, reviews + other.reviews, learning + other.learning,
                    words + other.words, introduced + other.introduced);
        }
    }

    /** Hạn mức học mới, hạn mức ôn và số lượt đã dùng của một bộ từ trong ngày. */
    public record Budget(int newLimit, int reviewLimit, long newUsed, long reviewUsed) {
        /** Tính số lượt học mới còn lại, thấp nhất là 0. */
        public int newRemaining() {
            return (int) Math.max(0, newLimit - newUsed);
        }

        /** Tính số lượt ôn còn lại, thấp nhất là 0. */
        public int reviewRemaining() {
            return (int) Math.max(0, reviewLimit - reviewUsed);
        }

        /**
         * Giới hạn số thẻ hiển thị theo lượt còn lại của bộ từ.
         * Ví dụ còn 12 thẻ mới và 1 lượt học mới thì hiển thị 1 thẻ mới.
         * Nhóm thẻ học lại trong ngày đã đến giờ hẹn được trả riêng, không bị cắt theo hạn mức ôn.
         */
        public StudyCountsDTO counts(Long collectionId, Long topicId, Totals totals) {
            return new StudyCountsDTO(collectionId, topicId, Math.min(totals.fresh, newRemaining()),
                    Math.min(totals.reviews, reviewRemaining()), totals.learning);
        }
    }

    /** Hạn mức theo bộ từ, tổng theo bộ từ và số liệu của từng topic trước khi cộng các topic con. */
    public record Snapshot(Map<Long, Budget> budgets, Map<Long, Totals> collections, Map<Long, Totals> topics) {
    }

    /**
     * Tính hạn mức và tổng số thẻ của các bộ từ tại cùng một thời điểm.
     *
     * @param userId người đang học
     * @param collectionIds các bộ từ cần thống kê
     * @param now thời điểm dùng để xét giờ đến hạn và xác định ngày học
     * @return hạn mức theo bộ từ và số liệu theo bộ từ, topic
     */
    public Snapshot snapshot(Long userId, List<Long> collectionIds, Instant now) {
        if (collectionIds.isEmpty())
            return new Snapshot(Map.of(), Map.of(), Map.of());
        // Ngày học bắt đầu lúc 0 giờ Việt Nam. Lịch đến hạn được so theo UTC trong truy vấn.
        LocalDate today = LocalDate.ofInstant(now, STUDY_ZONE);
        Instant start = today.atStartOfDay(STUDY_ZONE).toInstant();
        Instant end = today.plusDays(1).atStartOfDay(STUDY_ZONE).toInstant();
        Map<Long, Totals> collections = new HashMap<>();
        Map<Long, Totals> topics = new HashMap<>();
        // Query trả một dòng cho mỗi topic. Cộng các dòng cùng bộ để lấy tổng của bộ từ.
        for (var row : queueRepository.topicStudyStats(userId, collectionIds,
                LocalDateTime.ofInstant(now, ZoneOffset.UTC), LocalDateTime.ofInstant(start, ZoneOffset.UTC),
                LocalDateTime.ofInstant(end, ZoneOffset.UTC), start, end, DUE_STATES, LEARNING_STATES)) {
            // dueCount đã gồm thẻ học lại trong ngày. Tách nhóm đó ra để áp hạn mức ôn đúng phần.
            Totals totals = new Totals(n(row.getNewCount()), n(row.getDueCount()) - n(row.getLearningCount()),
                    n(row.getLearningCount()), n(row.getWordCount()), n(row.getNewStarted()));
            topics.put(row.getTopicId(), totals);
            collections.merge(row.getCollectionId(), totals, Totals::plus);
        }
        // Đọc cấu hình của user theo lô. Bộ chưa được chỉnh sẽ dùng giới hạn mặc định.
        var settings = settingsRepository.findByUserIdAndCollectionIdIn(userId, collectionIds).stream()
                .collect(Collectors.toMap(s -> s.getCollection().getId(), Function.identity()));
        // Đếm các thẻ có lịch từ trước hôm nay và đã được chấm hôm nay. Mỗi thẻ chỉ tính một lượt.
        var usage = dailyCardRepository.reviewUsage(userId, collectionIds, today, start).stream()
                .collect(Collectors.toMap(StudyDailyCardRepository.ReviewUsage::getCollectionId,
                        r -> n(r.getReviewCount())));
        // Lượt học mới đã dùng lấy từ số lịch FSRS được tạo trong ngày, tức trường introduced ở trên.
        Map<Long, Budget> budgets = new HashMap<>();
        for (Long id : collectionIds) {
            var setting = settings.get(id);
            budgets.put(id, new Budget(setting == null ? CollectionStudySettingsService.DEFAULT_NEW_PER_DAY : setting.getNewCardsPerDay(),
                    setting == null ? CollectionStudySettingsService.DEFAULT_REVIEW_PER_DAY : setting.getReviewCardsPerDay(),
                    collections.getOrDefault(id, Totals.EMPTY).introduced, usage.getOrDefault(id, 0L)));
        }
        return new Snapshot(budgets, collections, topics);
    }

    /** Tính số thẻ có thể học theo từng bộ hệ thống hoặc bộ riêng của user, có thể lọc theo loại bộ. */
    public List<StudyCountsDTO> allCounts(Long userId, CollectionType type) {
        var collections = collectionRepository.findByTypeOrOwnerId(CollectionType.SYSTEM, userId).stream()
                .filter(c -> type == null || c.getType() == type).toList();
        List<Long> ids = collections.stream().map(c -> c.getId()).toList();
        Snapshot snapshot = snapshot(userId, ids, Instant.now());
        return ids.stream().map(id -> snapshot.budgets.get(id).counts(id, null,
                snapshot.collections.getOrDefault(id, Totals.EMPTY))).toList();
    }

    /** Tính số thẻ cho màn chi tiết bộ từ, gồm tổng cả bộ và tổng từng nhánh topic. */
    public CollectionStudyOverviewDTO overview(Long userId, Long collectionId) {
        settingsService.accessibleCollection(userId, collectionId);
        Snapshot snapshot = snapshot(userId, List.of(collectionId), Instant.now());
        Budget budget = snapshot.budgets.get(collectionId);
        // Ẩn topic khỏi danh sách chọn riêng. Các thẻ đang ôn trong topic đó vẫn tính vào tổng của collection.
        List<Topic> topics = topicRepository.findByCollectionId(collectionId).stream()
                .filter(topic -> topic.getHiddenAt() == null).toList();
        // Lập danh sách topic con để số trên một topic cha bao gồm cả thẻ trong các nhánh bên dưới.
        Map<Long, List<Long>> children = new HashMap<>();
        for (Topic topic : topics) {
            if (topic.getParent() != null) {
                children.computeIfAbsent(topic.getParent().getId(), k -> new ArrayList<>()).add(topic.getId());
            }
        }
        // Tính tổng từng nhánh rồi áp hạn mức chung của bộ. Ví dụ hai topic cùng hiển thị còn 1 lượt mới
        // vì chúng dùng chung 1 lượt của bộ, và lượt này sẽ được tính vào bộ khi user chấm một thẻ.
        Map<Long, Totals> subtrees = new HashMap<>();
        List<StudyCountsDTO> counts = topics.stream().map(topic -> budget.counts(collectionId, topic.getId(),
                subtree(topic.getId(), snapshot.topics, children, subtrees, new HashSet<>()))).toList();
        return new CollectionStudyOverviewDTO(budget.counts(collectionId, null,
                snapshot.collections.getOrDefault(collectionId, Totals.EMPTY)), counts);
    }

    /**
     * Cộng số thẻ gắn trực tiếp vào topic với số thẻ trong các nhánh con.
     * Ví dụ topic cha có 2 thẻ mới và topic con có 3 thì tổng nhánh là 5.
     */
    private static Totals subtree(Long id, Map<Long, Totals> direct, Map<Long, List<Long>> children,
                                  Map<Long, Totals> memo, Set<Long> path) {
        // Dùng lại tổng đã tính. Nếu gặp lại một ID trên đường đi hiện tại thì dữ liệu có vòng lặp.
        if (memo.containsKey(id)) return memo.get(id);
        if (!path.add(id)) throw new IllegalStateException("Cycle in topic tree");
        Totals total = direct.getOrDefault(id, Totals.EMPTY);
        for (Long child : children.getOrDefault(id, List.of())) {
            total = total.plus(subtree(child, direct, children, memo, path));
        }
        path.remove(id);
        memo.put(id, total);
        return total;
    }

    /** Quy giá trị thống kê null từ truy vấn về 0 để cộng dồn. */
    private static long n(Long value) {
        return value == null ? 0L : value;
    }
}
