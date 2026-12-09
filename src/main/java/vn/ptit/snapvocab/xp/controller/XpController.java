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
	@Operation(summary = "Total XP, current level with progress to the next, and recent XP events (MH-STATS-02)")
	public ResponseEntity<XpOverviewDTO> xp() {
		return ResponseEntity.ok(xpService.getOverview(currentUserId()));
	}

	@GetMapping("/levels")
	@Operation(summary = "Every level with its XP threshold, title and reward, plus the learner's current level")
	public ResponseEntity<LevelRoadmapDTO> levels() {
		return ResponseEntity.ok(levelUpService.roadmap(currentUserId()));
	}

	@GetMapping("/level-ups/pending")
	@Operation(summary = "Level-ups the app has not celebrated yet, lowest first, with what each one paid")
	public ResponseEntity<List<LevelUpDTO>> pendingLevelUps() {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(levelUpService.pending(currentUserId()));
	}

	@PostMapping("/level-ups/seen")
	@Operation(summary = "Mark level-ups as celebrated (1-50 ids); unknown or already seen ids are ignored")
	public ResponseEntity<SeenLevelUpsResultDTO> seenLevelUps(@RequestBody SeenLevelUpsRequest request) {
		return ResponseEntity.ok(levelUpService.markSeen(currentUserId(), request.ids()));
	}

	private static Long currentUserId() {
		return SecurityUtils.getCurrentUserId().orElseThrow(() -> new AccessDeniedException("Authentication required"));
	}
}
