package vn.ptit.snapvocab.vocab.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.ptit.snapvocab.vocab.domain.dto.template.TemplateDTO;
import vn.ptit.snapvocab.vocab.domain.dto.template.UpdateTemplateRequest;
import vn.ptit.snapvocab.vocab.service.AdminTemplateService;

/** API quản trị mẫu hệ thống. Luồng đọc mẫu của app vẫn dùng API schema. */
@RestController
@RequestMapping("/api/admin/templates")
@RequiredArgsConstructor
@Tag(name = "Admin Card Templates")
public class AdminTemplateController {

	private final AdminTemplateService service;

	@PutMapping("/{id}")
	@Operation(summary = "Đổi phần hiển thị của template hệ thống. Cần version, có kiểm tra các trường dùng cho quiz và ghi audit")
	public ResponseEntity<TemplateDTO> update(@PathVariable Long id, @Valid @RequestBody UpdateTemplateRequest body) {
		return ResponseEntity.ok(service.update(id, body));
	}

	@PostMapping("/{id}/default")
	@Operation(summary = "Đặt template mặc định để app hiển thị thẻ. Cần version và có ghi audit")
	public ResponseEntity<TemplateDTO> makeDefault(@PathVariable Long id,
			@Valid @RequestBody UpdateTemplateRequest.DefaultRequest body) {
		return ResponseEntity.ok(service.makeDefault(id, body.version()));
	}
}
