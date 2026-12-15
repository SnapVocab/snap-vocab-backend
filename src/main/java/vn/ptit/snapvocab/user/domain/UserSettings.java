package vn.ptit.snapvocab.user.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.LocalTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import vn.ptit.snapvocab.common.domain.BaseTimeEntity;

/**
 * Thiết lập riêng của mỗi user, tách khỏi hồ sơ để lấy khi cần.
 * Tạo dòng mặc định ở lần đọc đầu tiên.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "user_settings")
public class UserSettings extends BaseTimeEntity {

	/** Dùng chung ID với user để mỗi tài khoản có một dòng thiết lập. */
	@Id
	@Column(name = "user_id")
	private Long userId;

	@MapsId
	@OneToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "user_id")
	private User user;

	/** Giờ địa phương để nhắc ôn mỗi ngày. Null là đã tắt. */
	@Column(name = "srs_reminder_at")
	private LocalTime srsReminderAt;

	@Builder.Default
	@Column(name = "push_enabled", nullable = false)
	private boolean pushEnabled = true;
}

