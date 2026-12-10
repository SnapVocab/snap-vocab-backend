package vn.ptit.snapvocab.adminstats.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.ptit.snapvocab.adminstats.dto.AdminOverviewDTO;
import vn.ptit.snapvocab.adminstats.service.AdminOverviewService;

/** Spring Security yêu cầu quyền ROLE_ADMIN để xem tổng quan quản trị. */
@RestController
@RequestMapping("/api/admin/overview")
@RequiredArgsConstructor
@Tag(name = "Admin Overview")
public class AdminOverviewController {

	private final AdminOverviewService service;

	/** Lấy các chỉ số từ nhiều bảng nghiệp vụ tại cùng mốc thời gian để dựng Dashboard. */
	@GetMapping
	@Operation(summary = "Tổng quan người học, lượt scan, nhãn nhận diện, coin, nhiệm vụ và doanh số")
	public ResponseEntity<AdminOverviewDTO> overview() {
		return ResponseEntity.ok(service.overview());
	}
}
