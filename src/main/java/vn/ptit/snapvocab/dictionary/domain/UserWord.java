package vn.ptit.snapvocab.dictionary.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import vn.ptit.snapvocab.common.domain.BaseCreatedAtEntity;
import vn.ptit.snapvocab.user.domain.User;

/** Liên kết giữa một user và mục từ họ chủ động lưu vào danh sách cá nhân. */
@Entity
@Table(name = "user_words",
        uniqueConstraints = @UniqueConstraint(name = "uk_user_words_user_word", columnNames = {"user_id", "word_id"}),
        indexes = @Index(name = "idx_user_words_user_created", columnList = "user_id, created_at, id"))
@Getter
@Setter
@NoArgsConstructor
public class UserWord extends BaseCreatedAtEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "word_id", nullable = false)
    private Word word;
}
