package dev.ikechi.launchkit.mail;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import jakarta.annotation.PreDestroy;
import jakarta.mail.internet.InternetAddress;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * Sends through Mailjet once {@code app.mail.enabled} is true. Until then a developer finds each letter in
 * the log, and production refuses, because the links in them are keys to people's accounts.
 */
@Component
@EnableConfigurationProperties(MailProperties.class)
class SmtpPost implements Post {

	private static final Logger log = LoggerFactory.getLogger(SmtpPost.class);

	private static final int ATTEMPTS = 3;

	private final JavaMailSender mail;

	private final MailProperties properties;

	private final boolean production;

	private final ExecutorService sending = Executors.newVirtualThreadPerTaskExecutor();

	SmtpPost(JavaMailSender mail, MailProperties properties, Environment environment) {
		this.mail = mail;
		this.properties = properties;
		this.production = environment.acceptsProfiles(Profiles.of("prod"));
		if (properties.enabled() && properties.from().isBlank()) {
			throw new IllegalStateException("APP_MAIL_FROM must be set when APP_MAIL_ENABLED is true");
		}
	}

	@Override
	public boolean ready() {
		return properties.enabled() || !production;
	}

	@Override
	public void deliver(Letter letter) {
		if (!properties.enabled()) {
			if (!production) {
				log.info("Email is off. To {}: {} {}", letter.to(), letter.subject(), letter.link());
			}
			return;
		}
		List<String> onlyTo = properties.onlyTo();
		if (!onlyTo.isEmpty() && onlyTo.stream().noneMatch(letter.to()::equalsIgnoreCase)) {
			log.info("An email was not sent: its address is not in APP_MAIL_ONLY_TO");
			return;
		}
		sending.submit(() -> send(letter));
	}

	private void send(Letter letter) {
		for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
			try {
				mail.send(message -> {
					MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
					helper.setFrom(new InternetAddress(properties.from()));
					helper.setTo(letter.to());
					helper.setSubject(letter.subject());
					helper.setText(letter.text() + "\n\n" + letter.link() + "\n");
				});
				return;
			}
			catch (RuntimeException ex) {
				// Without the address or the link, which don't belong in a log
				log.warn("An email failed, attempt {} of {}: {}", attempt, ATTEMPTS, ex.getClass().getSimpleName());
			}
			try {
				Thread.sleep(Duration.ofSeconds(2L * attempt));
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				return;
			}
		}
	}

	@PreDestroy
	void finish() {
		sending.close();
	}

}
