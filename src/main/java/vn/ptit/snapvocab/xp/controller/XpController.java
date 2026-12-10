package vn.ptit.snapvocab.xp.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.ptit.snapvocab.security.SecurityUtils;
import vn.ptit.snapvocab.xp.domain.dto.LevelRoadmapDTO;
import vn.ptit.snapvocab.xp.domain.dto.LevelUpDTO;
import vn.ptit.snapvocab.xp.domain.dto.SeenLevelUpsRequest;
import vn.ptit.snapvocab.xp.domain.dto.SeenLevelUpsResultDTO;
import vn.ptit.snapvocab.xp.domain.dto.XpOverviewDTO;
import vn.ptit.snapvocab.xp.service.LevelUpService;
import vn.ptit.snapvocab.xp.service.XpService;

@RestController
@RequestMapping("/api/gamification")
@RequiredArgsConstructor
@Tag(name = "Gamification")
public class XpController {

	private final XpService xpService;
	private final LevelUpService levelUpService;

	@GetMapping("/xp")
	@Operation(summary = "Tổng XP, tiến độ lên cấp kế tiếp và các lần cộng XP gần đây")
	public ResponseEntity<XpOverviewDTO> xp() {
		return ResponseEntity.ok(xpService.getOverview(currentUserId()));
	}

	@GetMapping("/levels")
	@Operation(summary = "Danh sách cấp độ, ngưỡng XP và phần thưởng, kèm cấp hiện tại của người học")
	public ResponseEntity<LevelRoadmapDTO> levels() {
		return ResponseEntity.ok(levelUpService.roadmap(currentUserId()));
	}

	@GetMapping("/level-ups/pending")
	@Operation(summary = "Các mốc lên cấp chưa xem và phần thưởng đã nhận, sắp từ cấp thấp đến cao")
	public ResponseEntity<List<LevelUpDTO>> pendingLevelUps() {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(levelUpService.pending(currentUserId()));
	}

	@PostMapping("/level-ups/seen")
	@Operation(summary = "Đánh dấu từ 1 đến 50 mốc lên cấp là đã xem. Bỏ qua ID lạ hoặc đã xem")
	public ResponseEntity<SeenLevelUpsResultDTO> seenLevelUps(@RequestBody SeenLevelUpsRequest request) {
		return ResponseEntity.ok(levelUpService.markSeen(currentUserId(), request.ids()));
	}

	private static Long currentUserId() {
		return SecurityUtils.getCurrentUserId().orElseThrow(() -> new AccessDeniedException("Authentication required"));
	}
}
