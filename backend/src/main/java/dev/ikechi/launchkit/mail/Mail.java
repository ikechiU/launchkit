package dev.ikechi.launchkit.mail;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import dev.ikechi.launchkit.auth.Secrets;
import dev.ikechi.launchkit.web.ApiProblemException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Real email, with daily limits so that LaunchKit can't be used to pester anyone. */
@Service
public class Mail {

	static final int MOST_TO_ONE_ADDRESS = 5;

	static final int MOST_FROM_ONE_PERSON = 20;

	private final JdbcClient db;

	private final Post post;

	private final MailProperties properties;

	private final Clock clock;

	Mail(JdbcClient db, Post post, MailProperties properties, Clock clock) {
		this.db = db;
		this.post = post;
		this.properties = properties;
		this.clock = clock;
	}

	/**
	 * Sends the letter once the change it belongs to is saved, and not at all if that fails.
	 *
	 * @param sender whose words are in it, or null if it is LaunchKit's own
	 * @return false if the address or the sender has reached the limit for today, and nothing will be sent
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public boolean send(Letter letter, Long sender) {
		if (!post.ready()) {
			throw unavailable("Email isn't set up here yet.");
		}
		// One at a time, or simultaneous requests could each see room for the last one
		db.sql("SELECT pg_advisory_xact_lock(7205)").query((row, n) -> true).single();
		OffsetDateTime now = clock.instant().atOffset(ZoneOffset.UTC);
		String recipient = Secrets.hash(letter.to());
		record Sent(int all, int toThem, int fromThem) {
		}
		Sent today = db.sql("""
				SELECT count(*) AS "all", count(*) FILTER (WHERE recipient = :recipient) AS to_them,
				       count(*) FILTER (WHERE sender_id = CAST(:sender AS bigint)) AS from_them
				FROM sent_emails WHERE at > :since""").param("recipient", recipient).param("sender", sender)
			.param("since", now.minusDays(1)).query(Sent.class).single();
		if (today.all() >= properties.mostADay()) {
			throw unavailable("LaunchKit has sent all the email it can today. Try again tomorrow.");
		}
		if (today.toThem() >= MOST_TO_ONE_ADDRESS || today.fromThem() >= MOST_FROM_ONE_PERSON) {
			return false;
		}
		db.sql("INSERT INTO sent_emails (recipient, sender_id, at) VALUES (:recipient, :sender, :at)")
			.param("recipient", recipient).param("sender", sender).param("at", now).update();
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				post.deliver(letter);
			}
		});
		return true;
	}

	private static ApiProblemException unavailable(String detail) {
		return new ApiProblemException(HttpStatus.SERVICE_UNAVAILABLE, "Email unavailable", detail);
	}

}
