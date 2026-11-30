package vn.ptit.snapvocab.common.exception;

import jakarta.servlet.http.HttpServletRequest;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import vn.ptit.snapvocab.audit.exception.AuditException;
import vn.ptit.snapvocab.badge.exception.BadgeException;
import vn.ptit.snapvocab.common.dto.RestResponse;
import vn.ptit.snapvocab.mission.exception.MissionException;
import vn.ptit.snapvocab.mnemonic.exception.MnemonicException;
import vn.ptit.snapvocab.share.exception.ShareException;
import vn.ptit.snapvocab.notification.exception.NotificationException;
import vn.ptit.snapvocab.quiz.exception.QuizException;
import vn.ptit.snapvocab.scan.exception.ScanException;
import vn.ptit.snapvocab.shop.exception.ShopException;
import vn.ptit.snapvocab.study.exception.StudyQuotaExceededException;
import vn.ptit.snapvocab.vocab.exception.ContentException;
import vn.ptit.snapvocab.vocab.exception.CollectionBusyException;
import vn.ptit.snapvocab.vocab.exception.CollectionHasLearningDataException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<RestResponse<Map<String, String>>> handleValidation(
			MethodArgumentNotValidException ex) {

		Map<String, String> errors = new HashMap<>();
		ex.getBindingResult().getFieldErrors()
				.forEach(err -> errors.put(err.getField(), err.getDefaultMessage()));

		RestResponse<Map<String, String>> response = RestResponse.<Map<String, String>>builder()
				.statusCode(400)
				.error("Validation failed")
				.data(errors)
				.build();

		return ResponseEntity.badRequest().body(response);
	}

	@ExceptionHandler(MissingServletRequestParameterException.class)
	public ResponseEntity<RestResponse<Object>> handleMissingServletRequestParameter(
			MissingServletRequestParameterException ex) {

		RestResponse<Object> response = RestResponse.builder()
				.statusCode(400)
				.error("Missing request parameter: " + ex.getParameterName())
				.build();

		return ResponseEntity.badRequest().body(response);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<RestResponse<Object>> handleUnreadableBody(HttpMessageNotReadableException ex) {

		RestResponse<Object> response = RestResponse.builder()
				.statusCode(400)
				.error("Malformed request body")
				.build();

		return ResponseEntity.badRequest().body(response);
	}

	@ExceptionHandler(AuthenticationException.class)
	public ResponseEntity<RestResponse<Object>> handleAuthentication(AuthenticationException ex) {

		RestResponse<Object> response = RestResponse.builder()
				.statusCode(401)
				.error(ex.getMessage())
				.build();

		return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
	}

	@ExceptionHandler(BadRequestAlertException.class)
	public ResponseEntity<RestResponse<Object>> handleBadRequest(BadRequestAlertException ex) {

		RestResponse<Object> response = RestResponse.builder()
				.statusCode(400)
				.error(ex.getMessage())
				.build();

		return ResponseEntity.badRequest().body(response);
	}

	@ExceptionHandler(IdInvalidException.class)
	public ResponseEntity<RestResponse<Object>> handleIdInvalid(IdInvalidException ex) {

		RestResponse<Object> response = RestResponse.builder()
				.statusCode(400)
				.error(ex.getMessage())
				.build();

		return ResponseEntity.badRequest().body(response);
	}

	@ExceptionHandler(ResourceNotFoundException.class)
	public ResponseEntity<RestResponse<Object>> handleNotFound(ResourceNotFoundException ex) {

		RestResponse<Object> response = RestResponse.builder()
				.statusCode(404)
				.error(ex.getMessage())
				.build();

		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
	}

	@ExceptionHandler(ResourceAlreadyExistException.class)
	public ResponseEntity<RestResponse<Object>> handleConflict(ResourceAlreadyExistException ex) {

		RestResponse<Object> response = RestResponse.builder()
				.statusCode(409)
				.error(ex.getMessage())
				.build();

		return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
	}

	@ExceptionHandler(CollectionHasLearningDataException.class)
	public ResponseEntity<RestResponse<Object>> handleCollectionHasLearningData(CollectionHasLearningDataException ex) {
		RestResponse<Object> response = RestResponse.builder()
				.statusCode(409)
				.error(CollectionHasLearningDataException.CODE)
				.data(java.util.Map.of("learners", ex.getLearners()))
				.build();

		return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
	}

	@ExceptionHandler(CollectionBusyException.class)
	public ResponseEntity<RestResponse<Object>> handleCollectionBusy(CollectionBusyException ex) {
		RestResponse<Object> response = RestResponse.builder()
				.statusCode(409)
				.error(CollectionBusyException.CODE)
				.build();

		return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
	}

	@ExceptionHandler(StudyQuotaExceededException.class)
	public ResponseEntity<RestResponse<Object>> handleStudyQuotaExceeded(StudyQuotaExceededException ex) {
		RestResponse<Object> response = RestResponse.builder()
				.statusCode(409)
				.error(ex.getMessage())
				.build();

		return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
	}

	@ExceptionHandler(UserNotActivatedException.class)
	public ResponseEntity<RestResponse<Object>> handleUserNotActivated(UserNotActivatedException ex) {

		RestResponse<Object> response = RestResponse.builder()
				.statusCode(403)
				.error(ex.getMessage())
				.build();

		return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
	}

	@ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
	public ResponseEntity<RestResponse<Object>> handleAccessDenied(
			org.springframework.security.access.AccessDeniedException ex) {

		RestResponse<Object> response = RestResponse.builder()
				.statusCode(403)
				.error(ex.getMessage())
				.build();

		return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
	}

	@ExceptionHandler(ScanException.class)
	public ResponseEntity<RestResponse<Object>> handleScan(ScanException ex) {

		log.warn("Scan failed with {}: {}", ex.getCode(), ex.getMessage());
		RestResponse<Object> response = RestResponse.builder()
				.statusCode(ex.getCode().getStatus().value())
				.error(ex.getCode().name())
				.data(ex.getDetails())
				.build();

		return ResponseEntity.status(ex.getCode().getStatus()).body(response);
	}

	@ExceptionHandler(QuizException.class)
	public ResponseEntity<RestResponse<Object>> handleQuiz(QuizException ex) {

		log.info("Quiz request rejected with {}: {}", ex.getCode(), ex.getMessage());
		RestResponse<Object> response = RestResponse.builder()
				.statusCode(ex.getCode().getStatus().value())
				.error(ex.getCode().name())
				.data(ex.getDetails())
				.build();

		return ResponseEntity.status(ex.getCode().getStatus()).body(response);
	}

	@ExceptionHandler(MnemonicException.class)
	public ResponseEntity<RestResponse<Object>> handleMnemonic(MnemonicException ex) {

		log.info("Mnemonic request rejected with {}: {}", ex.getCode(), ex.getMessage());
		RestResponse<Object> response = RestResponse.builder()
				.statusCode(ex.getCode().getStatus().value())
				.error(ex.getCode().name())
				.data(ex.getDetails())
				.build();

		return ResponseEntity.status(ex.getCode().getStatus()).body(response);
	}

	@ExceptionHandler(ShareException.class)
	public ResponseEntity<RestResponse<Object>> handleShare(ShareException ex) {

		log.info("Share request rejected with {}: {}", ex.getCode(), ex.getMessage());
		RestResponse<Object> response = RestResponse.builder()
				.statusCode(ex.getCode().getStatus().value())
				.error(ex.getCode().name())
				.data(ex.getDetails())
				.build();

		return ResponseEntity.status(ex.getCode().getStatus()).body(response);
	}

	@ExceptionHandler(ShopException.class)
	public ResponseEntity<RestResponse<Object>> handleShop(ShopException ex) {

		log.info("Shop request rejected with {}: {}", ex.getCode(), ex.getMessage());
		RestResponse<Object> response = RestResponse.builder()
				.statusCode(ex.getCode().getStatus().value())
				.error(ex.getCode().name())
				.data(ex.getDetails())
				.build();

		return ResponseEntity.status(ex.getCode().getStatus()).body(response);
	}

	@ExceptionHandler(BadgeException.class)
	public ResponseEntity<RestResponse<Object>> handleBadge(BadgeException ex) {

		log.info("Badge request rejected with {}: {}", ex.getCode(), ex.getMessage());
		RestResponse<Object> response = RestResponse.builder()
				.statusCode(ex.getCode().getStatus().value())
				.error(ex.getCode().name())
				.data(ex.getDetails())
				.build();

		return ResponseEntity.status(ex.getCode().getStatus()).body(response);
	}

	@ExceptionHandler(ContentException.class)
	public ResponseEntity<RestResponse<Object>> handleContent(ContentException ex) {

		log.info("Content request rejected with {}: {}", ex.getCode(), ex.getMessage());
		RestResponse<Object> response = RestResponse.builder()
				.statusCode(ex.getCode().getStatus().value())
				.error(ex.getCode().name())
				.data(ex.getDetails())
				.build();

		return ResponseEntity.status(ex.getCode().getStatus()).body(response);
	}

	@ExceptionHandler(AuditException.class)
	public ResponseEntity<RestResponse<Object>> handleAudit(AuditException ex) {

		log.info("Admin request rejected with {}: {}", ex.getCode(), ex.getMessage());
		RestResponse<Object> response = RestResponse.builder()
				.statusCode(ex.getCode().getStatus().value())
				.error(ex.getCode().name())
				.data(ex.getDetails())
				.build();

		return ResponseEntity.status(ex.getCode().getStatus()).body(response);
	}

	@ExceptionHandler(MissionException.class)
	public ResponseEntity<RestResponse<Object>> handleMission(MissionException ex) {

		if (ex.getStatus().is5xxServerError()) {
			log.error("Mission request failed with {}: {}", ex.getCode(), ex.getMessage());
		} else {
			log.info("Mission request rejected with {}: {}", ex.getCode(), ex.getMessage());
		}
		RestResponse<Object> response = RestResponse.builder()
				.statusCode(ex.getStatus().value())
				.error(ex.getCode().name())
				.data(ex.getDetails())
				.build();

		return ResponseEntity.status(ex.getStatus()).body(response);
	}

	@ExceptionHandler(NotificationException.class)
	public ResponseEntity<RestResponse<Object>> handleNotification(NotificationException ex) {

		log.info("Notification request rejected with {}: {}", ex.getCode(), ex.getMessage());
		RestResponse<Object> response = RestResponse.builder()
				.statusCode(ex.getCode().getStatus().value())
				.error(ex.getCode().name())
				.build();

		return ResponseEntity.status(ex.getCode().getStatus()).body(response);
	}

	/** {@code ?size=abc} or {@code /notifications/abc/read}: a client error, not the 500 below. */
	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	public ResponseEntity<RestResponse<Object>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {

		RestResponse<Object> response = RestResponse.builder()
				.statusCode(400)
				.error("Invalid parameter: " + ex.getName())
				.build();

		return ResponseEntity.badRequest().body(response);
	}

	/**
	 * Only a duplicate key is a race worth retrying (409). CHECK, FK, NOT NULL or too-long data is a
	 * server bug (500), so it is not masked as "busy". Never leak SQL to the client.
	 */
	@ExceptionHandler(DataIntegrityViolationException.class)
	public ResponseEntity<RestResponse<Object>> handleDataIntegrity(DataIntegrityViolationException ex,
			HttpServletRequest request) {

		if (!isDuplicateKey(ex)) {
			log.error("Data integrity violation for {} {}", request.getMethod(), request.getRequestURI(), ex);
			RestResponse<Object> response = RestResponse.builder()
					.statusCode(500)
					.error("INTERNAL_ERROR")
					.build();
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
		}
		log.warn("Duplicate key: {}", ex.getMostSpecificCause().getMessage());
		RestResponse<Object> response = RestResponse.builder()
				.statusCode(409)
				.error("CONCURRENT_MODIFICATION")
				.build();

		return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
	}

	/** MySQL ER_DUP_ENTRY (1062); every integrity error shares SQLState 23000, so the vendor code decides. */
	static boolean isDuplicateKey(Throwable ex) {
		for (Throwable t = ex; t != null; t = t.getCause()) {
			if (t instanceof DuplicateKeyException || (t instanceof SQLException sql && sql.getErrorCode() == 1062)) {
				return true;
			}
		}
		return false;
	}

	/** Unexpected failure: a fixed code for the client, the details only in the server log. */
	@ExceptionHandler(RuntimeException.class)
	public ResponseEntity<RestResponse<Object>> handleRuntime(RuntimeException ex, HttpServletRequest request) {

		log.error("Unhandled exception for {} {}", request.getMethod(), request.getRequestURI(), ex);
		RestResponse<Object> response = RestResponse.builder()
				.statusCode(500)
				.error("INTERNAL_ERROR")
				.build();

		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
	}
}

