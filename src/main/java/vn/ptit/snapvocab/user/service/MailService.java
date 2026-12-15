package vn.ptit.snapvocab.user.service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Year;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

/** Gửi email xác thực, đặt lại mật khẩu và cảnh báo vận hành. */
@Service
@RequiredArgsConstructor
public class MailService {

	public final TemplateEngine templateEngine;
	private final JavaMailSender javaMailSender;
	@Value("${spring.mail.username}")
	private String from;

	/** Tạo nội dung email chứa mã xác minh rồi gửi cho user đăng ký. */
	@Async
	public void sendVerificationEmail(
			String to,
			String code,
			Duration ttl
	) throws MessagingException {

		Context context = new Context();
		context.setVariable("code", code);
		context.setVariable("ttl", ttl.toMinutes() + " minutes");
		context.setVariable("year", Year.now().getValue());

		String html = templateEngine.process("activationEmail", context);

		MimeMessage message = javaMailSender.createMimeMessage();

		MimeMessageHelper helper = new MimeMessageHelper(
				message,
				MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED,
				StandardCharsets.UTF_8.name());

		helper.setFrom(from);
		helper.setTo(to);
		helper.setSubject("SnapVocab - Verify your email");
		helper.setText(html, true);

		javaMailSender.send(message);
	}

	/** Gửi mã xác minh dùng trong màn hình đặt lại mật khẩu. */
	@Async
	public void sendPasswordResetEmail(
			String to,
			String code,
			Duration ttl
	) throws MessagingException {

		Context context = new Context();
		context.setVariable("code", code);
		context.setVariable("ttl", ttl.toMinutes() + " minutes");
		context.setVariable("year", Year.now().getValue());

		String html = templateEngine.process("passwordResetEmail", context);

		MimeMessage message = javaMailSender.createMimeMessage();

		MimeMessageHelper helper = new MimeMessageHelper(
				message,
				MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED,
				StandardCharsets.UTF_8.name());

		helper.setFrom(from);
		helper.setTo(to);
		helper.setSubject("SnapVocab - Reset your password");
		helper.setText(html, true);

		javaMailSender.send(message);
	}

	/** Gửi email văn bản cho người vận hành hệ thống, tách khỏi email xác minh của người học. */
	@Async
	public void sendOpsAlert(String to, String subject, String text) {
		SimpleMailMessage message = new SimpleMailMessage();
		message.setFrom(from);
		message.setTo(to);
		message.setSubject(subject);
		message.setText(text);
		javaMailSender.send(message);
	}
}

