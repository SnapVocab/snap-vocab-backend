package vn.ptit.snapvocab.mission.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.ptit.snapvocab.mission.domain.dto.DailyMissionsDTO;
import vn.ptit.snapvocab.mission.domain.dto.MissionClaimResultDTO;
import vn.ptit.snapvocab.mission.service.DailyMissionService;
import vn.ptit.snapvocab.security.SecurityUtils;

/** API đọc nhiệm vụ và nhận thưởng của người học. Lấy user hiện tại từ thông tin JWT. */
@RestController
@RequestMapping("/api/me/daily-missions")
@RequiredArgsConstructor
@Tag(name = "Daily Mission")
public class DailyMissionController {

	private final DailyMissionService dailyMissionService;

	@GetMapping
	@Operation(summary = "Lấy năm nhiệm vụ hôm nay theo giờ Việt Nam, gán bộ ở lần gọi đầu tiên")
	public ResponseEntity<DailyMissionsDTO> today() {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(dailyMissionService.getToday(currentUserId()));
	}

	/** User lấy từ JWT, missionId lấy từ đường dẫn. Khóa request giúp nhận lại biên nhận cũ nếu gửi lại. */
	@PostMapping("/{id}/claim")
	@Operation(summary = "Nhận thưởng cho một nhiệm vụ đã hoàn thành hôm nay. Idempotency-Key giúp xử lý khi app gửi lại")
	public ResponseEntity<MissionClaimResultDTO> claim(@PathVariable Long id,
			@RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
		return ResponseEntity.ok(dailyMissionService.claim(currentUserId(), id, idempotencyKey));
	}

	private static Long currentUserId() {
		return SecurityUtils.getCurrentUserId().orElseThrow(() -> new AccessDeniedException("Authentication required"));
	}
}
