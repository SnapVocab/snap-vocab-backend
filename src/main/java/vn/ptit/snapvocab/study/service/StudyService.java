package vn.ptit.snapvocab.study.service;

import io.github.openspacedrepetition.Card;
import io.github.openspacedrepetition.Rating;
import io.github.openspacedrepetition.Scheduler;
import io.github.openspacedrepetition.State;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import vn.ptit.snapvocab.common.exception.ResourceNotFoundException;
import vn.ptit.snapvocab.mnemonic.dto.MnemonicDTO;
import vn.ptit.snapvocab.mnemonic.service.MnemonicService;
import vn.ptit.snapvocab.mission.domain.enumeration.MissionTriggerEvent;
import vn.ptit.snapvocab.mission.service.MissionFacts;
import vn.ptit.snapvocab.mission.service.MissionTracker;
import vn.ptit.snapvocab.progress.repository.LearningEventRepository;
import vn.ptit.snapvocab.progress.service.ProgressService;
import vn.ptit.snapvocab.security.AuthoritiesConstants;
import vn.ptit.snapvocab.shop.service.Economy;
import vn.ptit.snapvocab.security.SecurityUtils;
import vn.ptit.snapvocab.study.domain.StudyDailyCard;
import vn.ptit.snapvocab.study.domain.dto.ReviewResultDTO;
import vn.ptit.snapvocab.study.domain.dto.SrsReviewCompletedEvent;
import vn.ptit.snapvocab.study.domain.dto.StudyCardDTO;
import vn.ptit.snapvocab.study.domain.CollectionStudySettings;
import vn.ptit.snapvocab.study.domain.dto.LibraryStudySettingsDTO;
import vn.ptit.snapvocab.study.domain.dto.StudyCollectionDTO;
import vn.ptit.snapvocab.study.domain.dto.StudyQueueDTO;
import vn.ptit.snapvocab.study.domain.dto.StudyTodayDTO;
import vn.ptit.snapvocab.study.exception.StudyQuotaExceededException;
import vn.ptit.snapvocab.study.repository.StudyDailyCardRepository;
import vn.ptit.snapvocab.study.repository.StudyDailyProgressRepository;
import vn.ptit.snapvocab.study.repository.StudyQueueRepository;
import vn.ptit.snapvocab.user.domain.User;
import vn.ptit.snapvocab.user.repository.UserRepository;
import vn.ptit.snapvocab.vocab.domain.Collection;
import vn.ptit.snapvocab.vocab.domain.FsrsRecord;
import vn.ptit.snapvocab.vocab.domain.Topic;
import vn.ptit.snapvocab.vocab.domain.TopicItem;
import vn.ptit.snapvocab.vocab.domain.enumeration.CardState;
import vn.ptit.snapvocab.vocab.domain.enumeration.CollectionType;
import vn.ptit.snapvocab.vocab.domain.dto.topic.TopicItemData;
import vn.ptit.snapvocab.vocab.repository.CollectionRepository;
import vn.ptit.snapvocab.vocab.repository.TopicItemRepository;
import vn.ptit.snapvocab.vocab.repository.TopicRepository;
import vn.ptit.snapvocab.vocab.service.TopicService;
import vn.ptit.snapvocab.xp.domain.XpSourceType;
import vn.ptit.snapvocab.xp.service.XpService;

/**
 * Lập hàng đợi học theo topic, collection hoặc toàn thư viện.
 * Khi nhận rating, kiểm tra quota, tính lịch ôn bằng FSRS rồi phát sự kiện tiến độ.
 */
@Service
@RequiredArgsConstructor
public class StudyService {

    /** XP cơ bản cho lần ôn đầu tiên của một thẻ trong ngày. XpService áp dụng booster nếu còn hạn. */
    static final int XP_PER_REVIEW = 2;
    /** Kích thước một lượt tải thẻ. Hạn mức học mỗi ngày tính riêng theo collection. */
    static final int STUDY_QUEUE_BATCH_SIZE = 20;
    private static final ZoneOffset FSRS_ZONE = ZoneOffset.UTC;
    // Chốt ngày học theo giờ Việt Nam để kết quả không phụ thuộc múi giờ của máy chủ.
    private static final ZoneId STUDY_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final List<CardState> REVIEWABLE_STATES = List.of(
            CardState.NEW, CardState.LEARNING, CardState.REVIEW, CardState.RELEARNING);

    private final StudyQueueRepository studyQueueRepository;
    private final StudyDailyProgressRepository dailyProgressRepository;
    private final StudyDailyCardRepository dailyCardRepository;
    private final CollectionStudyPlanner collectionPlanner;
    private final vn.ptit.snapvocab.study.repository.CollectionStudySettingsRepository collectionSettingsRepository;
    private final TopicRepository topicRepository;
    private final TopicItemRepository topicItemRepository;
    private final CollectionRepository collectionRepository;
    private final UserRepository userRepository;
    private final TopicService topicService;
    private final XpService xpService;
    private final MissionTracker missionTracker;
    private final LearningEventRepository learningEventRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final MnemonicService mnemonicService;
    private final Scheduler scheduler = Scheduler.builder().build();
    /** Bật để ghi thêm trạng thái thẻ và khả năng nhớ trước lượt ôn vào sự kiện học. */
    @Value("${snapvocab.study.review-metadata:true}")
    private boolean reviewMetadata = true;

    /** Lập hàng đợi thẻ trong topic gốc và các topic con mà user được học. */
    @Transactional
    public StudyQueueDTO getQueue(Long userId, Long rootTopicId) {
        Topic topic = getAccessibleTopic(userId, rootTopicId);
        return buildQueue(userId, Map.of(topic.getCollection().getId(),
                topicRepository.findDescendantIdsIncludingSelf(rootTopicId)));
    }

    /** Lập hàng đợi thẻ theo hạn mức học mới và ôn tập của một collection. */
    @Transactional
    public StudyQueueDTO getCollectionQueue(Long userId, Long collectionId) {
        getAccessibleCollection(userId, collectionId);
        return buildQueue(userId, Map.of(collectionId, topicRepository.findIdsByCollectionId(collectionId)));
    }

    /** Lấy hàng đợi của tab Học từ các collection trong thư viện của user. */
    @Transactional
    public StudyQueueDTO getTodayQueue(Long userId) {
        Map<Long, List<Long>> scopes = new LinkedHashMap<>();
        for (Collection collection : activeLibraryCollections(userId)) {
            scopes.put(collection.getId(), topicRepository.findIdsByCollectionId(collection.getId()));
        }
        return buildQueue(userId, scopes);
    }

    /** Tóm tắt hạn mức và số thẻ còn có thể học hôm nay. */
    @Transactional(readOnly = true)
    public StudyTodayDTO getToday(Long userId) {
        List<Collection> collections = activeLibraryCollections(userId);
        List<Long> collectionIds = collections.stream().map(Collection::getId).toList();
        var snapshot = collectionPlanner.snapshot(userId, collectionIds, Instant.now());
        long due = 0;
        int fresh = 0;
        int newPerDay = 0;
        long words = 0;
        for (Long id : collectionIds) {
            var totals = snapshot.collections().getOrDefault(id, CollectionStudyPlanner.Totals.EMPTY);
            var budget = snapshot.budgets().get(id);
            var counts = budget.counts(id, null, totals);
            due += counts.getDueCount();
            fresh = Math.toIntExact(Math.min(Integer.MAX_VALUE, (long) fresh + counts.newCount()));
            newPerDay = Math.toIntExact(Math.min(Integer.MAX_VALUE, (long) newPerDay + budget.newLimit()));
            words += totals.words();
        }
        int limit = STUDY_QUEUE_BATCH_SIZE;
        List<Long> topicIds = collectionIds.isEmpty() ? List.of() : topicRepository.findIdsByCollectionIdIn(collectionIds);
        LocalDateTime endOfTomorrow = LocalDate.now(STUDY_ZONE).plusDays(2).atStartOfDay(STUDY_ZONE)
                .withZoneSameInstant(FSRS_ZONE).toLocalDateTime();
        long tomorrow = topicIds.isEmpty() ? 0 : studyQueueRepository.countDue(userId, topicIds, endOfTomorrow, REVIEWABLE_STATES);
        return new StudyTodayDTO(due, fresh, (int) Math.min(limit, due + fresh),
                (int) dailyCardRepository.countByUserIdAndStudyDate(userId, LocalDate.now(STUDY_ZONE)),
                newPerDay, false, false, tomorrow, words);
    }

    /** Danh sách bộ từ của user, ưu tiên bộ có nhiều thẻ đến hạn rồi đến bộ được học gần đây. */
    @Transactional(readOnly = true)
    public List<StudyCollectionDTO> getLibrary(Long userId) {
        Map<Long, StudyQueueRepository.StudiedCollection> studied = studyQueueRepository
                .findStudiedCollections(userId, endOfTodayUtc(), REVIEWABLE_STATES).stream()
                .collect(Collectors.toMap(StudyQueueRepository.StudiedCollection::getCollectionId, Function.identity()));
        List<Collection> collections = activeLibraryCollections(userId);
        if (collections.isEmpty()) {
            return List.of();
        }
        Map<Long, Long> wordCounts = topicItemRepository
                .countByCollectionIds(collections.stream().map(Collection::getId).toList()).stream()
                .collect(Collectors.toMap(TopicItemRepository.CollectionWordCount::getCollectionId,
                        TopicItemRepository.CollectionWordCount::getTotal));
        var snapshot = collectionPlanner.snapshot(userId, collections.stream().map(Collection::getId).toList(), Instant.now());
        return collections.stream()
                .map(collection -> {
                    StudyQueueRepository.StudiedCollection stats = studied.get(collection.getId());
                    return new StudyCollectionDTO(collection.getId(), collection.getName(), collection.getTranslation(),
                            collection.getType(), wordCounts.getOrDefault(collection.getId(), 0L),
                            snapshot.budgets().get(collection.getId()).counts(collection.getId(), null,
                                    snapshot.collections().getOrDefault(collection.getId(), CollectionStudyPlanner.Totals.EMPTY)).getDueCount(),
                            snapshot.budgets().get(collection.getId()).counts(collection.getId(), null,
                                    snapshot.collections().getOrDefault(collection.getId(), CollectionStudyPlanner.Totals.EMPTY)).newCount(),
                            stats == null ? null : stats.getLastReview());
                })
                .sorted(Comparator.comparingLong(StudyCollectionDTO::dueCount).reversed()
                        .thenComparing(StudyCollectionDTO::lastStudiedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(StudyCollectionDTO::id, Comparator.reverseOrder()))
                .toList();
    }

    /**
     * Chọn tối đa 20 thẻ cho một lần tải. Ưu tiên thẻ học lại trong ngày, thẻ ôn, rồi thẻ mới.
     *
     * @param userId người đang học
     * @param topicIdsByCollection các topic được phép lấy thẻ, nhóm theo bộ từ để dùng chung hạn mức
     * @return danh sách thẻ theo thứ tự app sẽ hiển thị
     */
    private StudyQueueDTO buildQueue(Long userId, Map<Long, List<Long>> topicIdsByCollection) {
        int limit = STUDY_QUEUE_BATCH_SIZE;
        Instant instant = Instant.now();
        LocalDateTime now = LocalDateTime.ofInstant(instant, FSRS_ZONE);
        // Xác định đầu và cuối ngày theo giờ Việt Nam rồi quy đổi sang UTC để so với lịch ôn trong DB.
        LocalDate today = LocalDate.ofInstant(instant, STUDY_ZONE);
        LocalDateTime dayStart = today.atStartOfDay(STUDY_ZONE).withZoneSameInstant(FSRS_ZONE).toLocalDateTime();
        LocalDateTime dayEnd = today.plusDays(1).atStartOfDay(STUDY_ZONE).withZoneSameInstant(FSRS_ZONE).toLocalDateTime();
        var budgets = collectionPlanner.snapshot(userId, new ArrayList<>(topicIdsByCollection.keySet()), instant).budgets();
        List<FsrsRecord> reviewCandidates = new ArrayList<>();
        List<TopicItem> newCandidates = new ArrayList<>();
        for (var collectionTopics : topicIdsByCollection.entrySet()) {
            List<Long> topicIds = collectionTopics.getValue();
            if (topicIds.isEmpty()) {
                continue;
            }
            var budget = budgets.get(collectionTopics.getKey());

            // Thẻ đang học đã chấm hôm nay quay lại đúng giờ hẹn, kể cả khi hết lượt ôn.
            reviewCandidates.addAll(studyQueueRepository.findIntradayLearning(userId, topicIds, now,
                    dayStart, CollectionStudyPlanner.LEARNING_STATES, PageRequest.of(0, limit)));

            // Thẻ ôn theo hạn mức có thể xuất hiện sớm trong ngày. Ví dụ 10 giờ sáng đã có thể ôn thẻ hẹn 20 giờ.
            if (budget.reviewRemaining() > 0) {
                reviewCandidates.addAll(studyQueueRepository.findQuotaReviews(userId, topicIds, dayEnd, dayStart,
                        REVIEWABLE_STATES, CollectionStudyPlanner.LEARNING_STATES,
                        PageRequest.of(0, Math.min(limit, budget.reviewRemaining()))));
            }
            // Hạn mức từ mới tính theo bộ từ. Thẻ mới là mục từ user chưa có lịch FSRS.
            newCandidates.addAll(findNewItems(userId, topicIds, Math.min(limit, budget.newRemaining())));
        }

        // Gom thẻ từ mọi bộ và ưu tiên thẻ học lại trong ngày. Cùng nhóm thì xếp theo giờ hẹn rồi theo ID mục từ.
        Comparator<FsrsRecord> reviewOrder = Comparator
                .comparingInt((FsrsRecord record) -> intradayLearning(record, dayStart) ? 0 : 1)
                .thenComparing(FsrsRecord::getDue)
                .thenComparing(record -> record.getTopicItem().getId());
        List<FsrsRecord> selectedReviews = reviewCandidates.stream()
                .sorted(reviewOrder)
                .limit(limit)
                .toList();

        // Thẻ mới lấp chỗ còn lại. Ví dụ đã chọn 18 thẻ ôn thì đợt này lấy tối đa 2 thẻ mới.
        List<TopicItem> selectedNewItems = newCandidates.stream()
                .sorted(Comparator.comparing(TopicItem::getId))
                .limit(limit - selectedReviews.size())
                .toList();
        return new StudyQueueDTO(limit, loadQueueCards(userId, selectedReviews, selectedNewItems));
    }

    /** Tải nội dung từ và gợi ý ghi nhớ theo lô, sau đó dựng thẻ theo thứ tự đã chọn. */
    private List<StudyCardDTO> loadQueueCards(Long userId, List<FsrsRecord> selectedReviews,
                                              List<TopicItem> selectedNewItems) {
        List<Long> itemIds = new ArrayList<>();
        selectedReviews.forEach(record -> itemIds.add(record.getTopicItem().getId()));
        selectedNewItems.forEach(item -> itemIds.add(item.getId()));
        if (itemIds.isEmpty()) {
            return List.of();
        }
        Map<Long, TopicItemData> dataById = topicService.getTopicItemsByIds(itemIds).stream()
                .collect(Collectors.toMap(TopicItemData::getTopicItemId, Function.identity()));
        Map<Long, MnemonicDTO> mnemonics = mnemonicService.mnemonicsOf(userId, itemIds);
        List<StudyCardDTO> cards = new ArrayList<>();
        for (FsrsRecord record : selectedReviews) {
            TopicItem item = record.getTopicItem();
            Topic topic = item.getTopic();
            cards.add(new StudyCardDTO(dataById.get(item.getId()), topic.getId(),
                    topic.getCollection().getName(), record.getState(), record.getDue(),
                    record.getForgetCount() == null ? 0 : record.getForgetCount(),
                    mnemonics.get(item.getId())));
        }
        // Thẻ mới chưa có giờ hẹn. Lượt chấm đầu tiên sẽ tạo lịch FSRS.
        for (TopicItem item : selectedNewItems) {
            cards.add(new StudyCardDTO(dataById.get(item.getId()), item.getTopic().getId(),
                    item.getTopic().getCollection().getName(), CardState.NEW, null, 0, null));
        }
        return cards;
    }

    private static boolean intradayLearning(FsrsRecord record, LocalDateTime dayStart) {
        return record != null && CollectionStudyPlanner.LEARNING_STATES.contains(record.getState())
                && record.getLastReview() != null && !record.getLastReview().isBefore(dayStart);
    }

    /**
     * Trả bộ từ và hạn mức ngày cho màn Giới hạn học theo bộ để app tải toàn bộ thiết lập trong một lần.
     */
    @Transactional(readOnly = true)
    public List<LibraryStudySettingsDTO> getLibrarySettings(Long userId) {
        List<Collection> collections = activeLibraryCollections(userId);
        if (collections.isEmpty()) {
            return List.of();
        }
        Map<Long, CollectionStudySettings> custom = collectionSettingsRepository
                .findByUserIdAndCollectionIdIn(userId, collections.stream().map(Collection::getId).toList()).stream()
                .collect(Collectors.toMap(s -> s.getCollection().getId(), Function.identity()));
        return collections.stream()
                .map(collection -> {
                    CollectionStudySettings settings = custom.get(collection.getId());
                    return new LibraryStudySettingsDTO(collection.getId(), collection.getName(), collection.getTranslation(),
                            collection.getType(),
                            settings == null ? CollectionStudySettingsService.DEFAULT_NEW_PER_DAY : settings.getNewCardsPerDay(),
                            settings == null ? CollectionStudySettingsService.DEFAULT_REVIEW_PER_DAY : settings.getReviewCardsPerDay(),
                            settings != null);
                })
                // Xếp bộ riêng trước bộ hệ thống. Trong mỗi nhóm, sắp theo tên.
                .sorted(Comparator.comparing((LibraryStudySettingsDTO row) -> row.type() != CollectionType.USER)
                        .thenComparing(LibraryStudySettingsDTO::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private List<Collection> activeLibraryCollections(Long userId) {
        Set<Long> ids = studyQueueRepository.findStudiedCollections(userId, endOfTodayUtc(), REVIEWABLE_STATES)
                .stream().map(StudyQueueRepository.StudiedCollection::getCollectionId)
                .collect(Collectors.toCollection(java.util.HashSet::new));
        ids.addAll(collectionSettingsRepository.findCollectionIdsByUserId(userId));
        return libraryCollections(userId, ids);
    }

    /** Thư viện gồm bộ từ riêng và bộ hệ thống user đã học hoặc đã cấu hình. */
    private List<Collection> libraryCollections(Long userId, Set<Long> studiedIds) {
        Map<Long, Collection> byId = new LinkedHashMap<>();
        collectionRepository.findByOwnerId(userId).forEach(collection -> byId.put(collection.getId(), collection));
        collectionRepository.findAllById(studiedIds).stream()
                .filter(collection -> collection.getType() == CollectionType.SYSTEM)
                .forEach(collection -> byId.putIfAbsent(collection.getId(), collection));
        return new ArrayList<>(byId.values());
    }

    private static LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(Instant.now(), FSRS_ZONE);
    }

    private static LocalDateTime endOfTodayUtc() {
        return LocalDate.now(STUDY_ZONE).plusDays(1).atStartOfDay(STUDY_ZONE)
                .withZoneSameInstant(FSRS_ZONE).toLocalDateTime();
    }

    private List<TopicItem> findNewItems(Long userId, List<Long> topicIds, int limit) {
        if (limit < 1) {
            return List.of();
        }
        if (topicIds.isEmpty()) {
            return List.of();
        }
        return studyQueueRepository.findNewItems(userId, topicIds, PageRequest.of(0, limit));
    }

    /** Nhận rating cho một thẻ trong cây topic đã chọn và chuyển sang luồng cập nhật FSRS. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReviewResultDTO submitRating(Long userId, Long rootTopicId, Long topicItemId, Rating rating) {
        return submitRating(userId, rootTopicId, topicItemId, rating, null);
    }

    /** Nhận rating cho một thẻ trong cây topic đã chọn và chuyển sang luồng cập nhật FSRS. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReviewResultDTO submitRating(Long userId, Long rootTopicId, Long topicItemId, Rating rating,
                                        String idempotencyKey) {
        Topic root = getAccessibleTopic(userId, rootTopicId);
        List<Long> topicIds = topicRepository.findDescendantIdsIncludingSelf(root.getId());
        TopicItem item = getItem(topicItemId);
        if (!topicIds.contains(item.getTopic().getId())) {
            throw new AccessDeniedException("Topic item is outside the selected study topic");
        }
        return review(userId, root.getCollection(), item, rating, idempotencyKey);
    }

    /** Kiểm tra thẻ thuộc collection đã chọn trước khi áp dụng rating. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReviewResultDTO submitCollectionRating(Long userId, Long collectionId, Long topicItemId,
                                                  Rating rating) {
        return submitCollectionRating(userId, collectionId, topicItemId, rating, null);
    }

    /** Kiểm tra thẻ thuộc collection đã chọn trước khi áp dụng rating. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReviewResultDTO submitCollectionRating(Long userId, Long collectionId, Long topicItemId,
                                                  Rating rating, String idempotencyKey) {
        Collection collection = getAccessibleCollection(userId, collectionId);
        TopicItem item = getItem(topicItemId);
        if (!collection.getId().equals(item.getTopic().getCollection().getId())) {
            throw new AccessDeniedException("Topic item is outside the selected collection");
        }
        return review(userId, collection, item, rating, idempotencyKey);
    }

    /** Chấm thẻ từ tab Học cho client chưa gửi khóa chống xử lý lặp. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReviewResultDTO submitTodayRating(Long userId, Long topicItemId, Rating rating) {
        return submitTodayRating(userId, topicItemId, rating, null);
    }

    /** Nhận rating từ tab Học. Tìm collection qua thẻ và kiểm tra quyền trước khi cập nhật FSRS. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReviewResultDTO submitTodayRating(Long userId, Long topicItemId, Rating rating, String idempotencyKey) {
        TopicItem item = getItem(topicItemId);
        Collection collection = item.getTopic().getCollection();
        ensureAccessible(userId, collection);
        return review(userId, collection, item, rating, idempotencyKey);
    }

    /**
     * App cũ có thể gửi rating mà thiếu {@code idempotencyKey}. Khi có key, lần gửi lại sẽ tìm sự kiện học
     * đã commit và trả trạng thái hiện tại của thẻ để tránh áp dụng rating lần hai.
     */
    private ReviewResultDTO review(Long userId, Collection collection, TopicItem item, Rating rating,
                                   String idempotencyKey) {
        String key = idempotencyKey == null ? null : Economy.requireKey(idempotencyKey);
        // Khóa theo user để xử lý tuần tự các lượt học. READ_COMMITTED giúp truy vấn quota
        // thấy lượt vừa commit trong lúc request này chờ khóa, kể cả khi đã đọc collection trước đó.
        // Giữ thứ tự lấy khóa thống nhất với quiz, progress và nhận thưởng nhiệm vụ.
        Economy.lockUser(userRepository, userId);
        if (key != null && learningEventRepository.existsBySourceKey(SrsReviewCompletedEvent.keyedSourceKey(userId, key))) {
            FsrsRecord done = studyQueueRepository.findForUpdate(userId, item.getId()).orElseThrow();
            return new ReviewResultDTO(item.getId(), done.getState(), done.getDue(), done.getStability(),
                    done.getDifficulty(), done.getReps(), done.getLapses(), 0, false, done.getForgetCount());
        }
        // Dùng cùng thời điểm để tính quota, lịch ôn và tiến độ nhiệm vụ của lượt chấm này.
        Instant reviewedAt = Economy.now();
        LocalDate today = LocalDate.ofInstant(reviewedAt, STUDY_ZONE);
        missionTracker.ensureAssigned(userId, today, reviewedAt);
        dailyProgressRepository.createIfMissing(userId, collection.getId(), today);
        dailyProgressRepository.findForUpdate(userId, collection.getId(), today)
                .orElseThrow(() -> new IllegalStateException("Daily progress row was not created"));

        // Kiểm tra thẻ đã chiếm một lượt trong hạn mức của bộ từ hôm nay chưa.
        // Ví dụ chấm thẻ 42 hai lần trong hôm nay. Cả hai rating cập nhật lịch nhưng chỉ lần đầu chiếm quota và nhận XP.
        boolean alreadyCounted = dailyCardRepository.existsByUserIdAndCollectionIdAndStudyDateAndTopicItemId(
                userId, collection.getId(), today, item.getId());
        FsrsRecord record = studyQueueRepository.findForUpdate(userId, item.getId()).orElse(null);
        Card previousCard = record == null ? newCard(item.getId()) : toFsrsCard(record);
        var budget = collectionPlanner.snapshot(userId, List.of(collection.getId()), reviewedAt)
                .budgets().get(collection.getId());
        LocalDateTime dayStart = today.atStartOfDay(STUDY_ZONE).withZoneSameInstant(FSRS_ZONE).toLocalDateTime();
        if (record == null && budget.newRemaining() == 0) {
            throw new StudyQuotaExceededException();
        }
        if (record != null && !alreadyCounted && !intradayLearning(record, dayStart) && budget.reviewRemaining() == 0) {
            throw new StudyQuotaExceededException();
        }
        boolean wasMastered = isMastered(record);
        // Lấy trạng thái thẻ trước khi chạy FSRS để ghi sự kiện phân tích. Lịch ôn được tính riêng.
        String stateBefore = null;
        Integer daysSince = null;
        Double retrievability = null;
        if (reviewMetadata) {
            stateBefore = record == null ? CardState.NEW.name() : record.getState().name();
            if (record != null && previousCard.getLastReview() != null) {
                daysSince = (int) Math.max(0, ChronoUnit.DAYS.between(previousCard.getLastReview(), reviewedAt));
                retrievability = Math.round(scheduler.getCardRetrievability(previousCard, reviewedAt) * 10_000) / 10_000.0;
            }
        }
        // FSRS tính trạng thái, ngày đến hạn và độ ổn định mới từ rating. Các dòng sau lưu lại kết quả đó.
        Card nextCard = scheduler.reviewCard(previousCard, rating, reviewedAt).card();

        if (record == null) {
            User user = userRepository.getReferenceById(userId);
            record = FsrsRecord.builder().user(user).topicItem(item).reps(0).lapses(0).forgetCount(0).build();
        }
        int reps = record.getReps() == null ? 0 : record.getReps();
        int lapses = record.getLapses() == null ? 0 : record.getLapses();
        if (rating == Rating.AGAIN && record.getState() == CardState.REVIEW) {
            lapses++;
        }
        record.setState(toDomainState(nextCard.getState()));
        record.setDue(LocalDateTime.ofInstant(nextCard.getDue(), FSRS_ZONE));
        record.setStability(nextCard.getStability().floatValue());
        record.setDifficulty(nextCard.getDifficulty().floatValue());
        record.setStep(nextCard.getStep());
        record.setLastReview(LocalDateTime.ofInstant(reviewedAt, FSRS_ZONE));
        record.setReps(reps + 1);
        record.setLapses(lapses);
        if (rating == Rating.AGAIN) {
            record.setForgetCount((record.getForgetCount() == null ? 0 : record.getForgetCount()) + 1);
        }
        studyQueueRepository.save(record);

        int xpAwarded = 0;
        if (!alreadyCounted) {
            StudyDailyCard dailyCard = new StudyDailyCard();
            dailyCard.setUser(userRepository.getReferenceById(userId));
            dailyCard.setCollection(collection);
            dailyCard.setStudyDate(today);
            dailyCard.setTopicItem(item);
            dailyCardRepository.save(dailyCard);
            // Chỉ cộng XP ở lần ôn đầu tiên của thẻ trong ngày học.
            xpAwarded = xpService.award(userId, XpSourceType.FLASHCARD_REVIEW, XP_PER_REVIEW,
                    "FLASHCARD_REVIEW:" + userId + ":" + item.getId() + ":" + today).getAmount();
        }
        // Mỗi rating hợp lệ tạo sự kiện học để ProgressEventListener cập nhật tiến độ.
        SrsReviewCompletedEvent event = new SrsReviewCompletedEvent(userId, collection.getId(), item.getId(),
                record.getReps(), rating, reviewedAt, key, stateBefore, daysSince, retrievability);
        eventPublisher.publishEvent(event);
        if (!alreadyCounted) {
            // Nhiệm vụ học thẻ đếm thẻ khác nhau trong ngày, nên lần chấm lại của cùng thẻ không tăng tiến độ.
            missionTracker.apply(userId, today, MissionTriggerEvent.SRS_REVIEW_COMPLETED,
                    "SRS_CARD_DAY:" + userId + ":" + item.getId() + ":" + today, MissionFacts.NONE, reviewedAt);
        }
        return new ReviewResultDTO(item.getId(), record.getState(), record.getDue(),
                record.getStability(), record.getDifficulty(), record.getReps(), record.getLapses(),
                xpAwarded, !wasMastered && isMastered(record), record.getForgetCount());
    }

    private static boolean isMastered(FsrsRecord record) {
        return record != null && record.getState() == CardState.REVIEW
                && record.getStability() >= ProgressService.MASTERED_STABILITY;
    }

    private TopicItem getItem(Long topicItemId) {
        return topicItemRepository.findById(topicItemId)
                .orElseThrow(() -> new ResourceNotFoundException("Topic item not found: " + topicItemId));
    }

    private Card newCard(Long topicItemId) {
        return Card.builder().cardId(Math.floorMod(topicItemId.hashCode(), Integer.MAX_VALUE)).build();
    }

    private Card toFsrsCard(FsrsRecord record) {
        if (record.getState() == CardState.SUSPENDED) {
            throw new IllegalStateException("Suspended cards cannot be reviewed");
        }
        Card.Builder builder = Card.builder()
                .cardId(Math.floorMod(record.getTopicItem().getId().hashCode(), Integer.MAX_VALUE))
                .state(toFsrsState(record.getState()))
                .step(record.getStep())
                .stability(record.getStability().doubleValue())
                .difficulty(record.getDifficulty().doubleValue())
                .due(record.getDue().toInstant(FSRS_ZONE));
        if (record.getLastReview() != null) {
            builder.lastReview(record.getLastReview().toInstant(FSRS_ZONE));
        }
        return builder.build();
    }

    private State toFsrsState(CardState state) {
        return switch (state) {
            case LEARNING -> State.LEARNING;
            case REVIEW -> State.REVIEW;
            case RELEARNING -> State.RELEARNING;
            case NEW -> State.LEARNING;
            case SUSPENDED -> throw new IllegalStateException("Suspended cards cannot be reviewed");
        };
    }

    private CardState toDomainState(State state) {
        return switch (state) {
            case LEARNING -> CardState.LEARNING;
            case REVIEW -> CardState.REVIEW;
            case RELEARNING -> CardState.RELEARNING;
        };
    }

    private Topic getAccessibleTopic(Long userId, Long topicId) {
        Topic topic = topicRepository.findById(topicId)
                .orElseThrow(() -> new ResourceNotFoundException("Topic not found: " + topicId));
        ensureAccessible(userId, topic.getCollection());
        return topic;
    }

    private Collection getAccessibleCollection(Long userId, Long collectionId) {
        Collection collection = collectionRepository.findById(collectionId)
                .orElseThrow(() -> new ResourceNotFoundException("Collection not found: " + collectionId));
        ensureAccessible(userId, collection);
        return collection;
    }

    private void ensureAccessible(Long userId, Collection collection) {
        boolean isAdmin = SecurityUtils.hasCurrentUserThisAuthority(AuthoritiesConstants.ADMIN);
        boolean isSystemCollection = collection.getType() == CollectionType.SYSTEM;
        boolean isOwner = collection.getOwner() != null && collection.getOwner().getId().equals(userId);
        if (!isSystemCollection && !isOwner && !isAdmin) {
            throw new AccessDeniedException("You do not have access to this collection");
        }
    }
}
