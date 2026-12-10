package vn.ptit.snapvocab.badge.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.ptit.snapvocab.badge.domain.dto.BadgesDTO;
import vn.ptit.snapvocab.badge.domain.dto.SeenBadgesRequest;
import vn.ptit.snapvocab.badge.domain.dto.SeenBadgesResultDTO;
import vn.ptit.snapvocab.badge.service.BadgeService;
import vn.ptit.snapvocab.security.SecurityUtils;

/** API huy hiệu của người học đang đăng nhập, lấy user từ JWT. */
@RestController
@RequestMapping("/api/me/badges")
@RequiredArgsConstructor
@Tag(name = "Badges")
public class BadgeController {

	private final BadgeService badgeService;

	@GetMapping
	@Operation(summary = "Xem huy hiệu và tiến độ đạt điều kiện")
	public ResponseEntity<BadgesDTO> list() {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(badgeService.getBadges(currentUserId()));
	}

	/** Đây là điểm trao huy hiệu và phần thưởng khi đủ điều kiện. Mở danh sách huy hiệu chỉ xem trạng thái. */
	@PostMapping("/sync")
	@Operation(summary = "Trao các huy hiệu đã đủ điều kiện rồi trả lại danh sách")
	public ResponseEntity<BadgesDTO> sync() {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(badgeService.sync(currentUserId()));
	}

	@PostMapping("/seen")
	@Operation(summary = "Đánh dấu từ 1 đến 50 huy hiệu đã mở là đã xem. Bỏ qua ID lạ hoặc đã xem")
	public ResponseEntity<SeenBadgesResultDTO> seen(@RequestBody SeenBadgesRequest request) {
		return ResponseEntity.ok(badgeService.markSeen(currentUserId(), request.badgeIds()));
	}

	private static Long currentUserId() {
		return SecurityUtils.getCurrentUserId().orElseThrow(() -> new AccessDeniedException("Authentication required"));
	}
}
