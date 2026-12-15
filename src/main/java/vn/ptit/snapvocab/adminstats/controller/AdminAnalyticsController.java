package vn.ptit.snapvocab.adminstats.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.ptit.snapvocab.adminstats.dto.AdminAnalyticsDTO;
import vn.ptit.snapvocab.adminstats.service.AdminAnalyticsService;

/** Spring Security yêu cầu quyền ROLE_ADMIN cho các API quản trị. */
@RestController
@RequestMapping("/api/admin/analytics")
@RequiredArgsConstructor
@Tag(name = "Admin Analytics")
public class AdminAnalyticsController {

	private final AdminAnalyticsService service;

	/** Nhận số ngày của kỳ hiện tại. Service dùng kỳ ngay trước với cùng độ dài làm mốc so sánh. */
	@GetMapping
	@Operation(summary = "Xu hướng học tập, giữ chân, kinh tế và scan trong 7, 30 hoặc 90 ngày")
	public ResponseEntity<AdminAnalyticsDTO> analytics(@RequestParam(defaultValue = "30") int days) {
		return ResponseEntity.ok(service.analytics(days));
	}
}
