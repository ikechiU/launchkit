package dev.ikechi.launchkit.account;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import dev.ikechi.launchkit.activity.Activity;
import dev.ikechi.launchkit.activity.Activity.Action;
import dev.ikechi.launchkit.auth.AuthService;
import dev.ikechi.launchkit.mail.Letter;
import dev.ikechi.launchkit.mail.Mail;
import dev.ikechi.launchkit.plan.Billing;
import dev.ikechi.launchkit.user.User;
import dev.ikechi.launchkit.web.ApiProblemException;
import dev.ikechi.launchkit.workspace.Role;
import dev.ikechi.launchkit.workspace.WorkspaceAccess;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Deleting accounts: when their owner asks, and when nobody has used them for 30 days. */
@Service
public class Accounts {

	private static final Logger log = LoggerFactory.getLogger(Accounts.class);

	static final Duration UNUSED = Duration.ofDays(30);

	/** Between the warning and the deletion. */
	static final Duration NOTICE = Duration.ofDays(7);

	private static final int BATCH = 20;

	private final JdbcClient db;

	private final TransactionTemplate transaction;

	private final AuthService auth;

	private final PasswordEncoder passwords;

	private final WorkspaceAccess access;

	private final Billing billing;

	private final Activity activity;

	private final Mail mail;

	private final Clock clock;

	private final String publicUrl;

	Accounts(JdbcClient db, TransactionTemplate transaction, AuthService auth, PasswordEncoder passwords, WorkspaceAccess access,
			Billing billing, Activity activity, Mail mail, Clock clock, @Value("${app.public-url}") String publicUrl) {
		this.db = db;
		this.transaction = transaction;
		this.auth = auth;
		this.passwords = passwords;
		this.access = access;
		this.billing = billing;
		this.activity = activity;
		this.mail = mail;
		this.clock = clock;
		this.publicUrl = publicUrl;
	}

	@Transactional
	public void delete(long userId, String password) {
		User user = auth.signedIn(userId);
		if (user.demoId() != null) {
			throw new ApiProblemException(HttpStatus.FORBIDDEN, "Only a demo", "This person is part of a demo, which is deleted by itself.");
		}
		if (user.passwordHash() == null || !passwords.matches(password, user.passwordHash())) {
			// Not 401: the session is fine
			throw new ApiProblemException(HttpStatus.FORBIDDEN, "Wrong password", "That password isn't right.");
		}
		db.sql("SELECT id FROM users WHERE id = :id FOR UPDATE").param("id", userId).query(Long.class).optional();
		close(user, false);
	}

	@Scheduled(initialDelayString = "PT2M", fixedDelayString = "PT1H")
	public void tidy() {
		OffsetDateTime now = now();
		db.sql("DELETE FROM refresh_tokens WHERE expires_at <= :now").param("now", now).update();
		db.sql("DELETE FROM email_links WHERE expires_at <= :now").param("now", now).update();
		db.sql("DELETE FROM sent_emails WHERE at <= :old").param("old", now.minusDays(1)).update();

		String toWarn = "demo_id IS NULL AND warned_at IS NULL AND last_seen_at <= :first";
		String toDelete = "demo_id IS NULL AND last_seen_at <= :first AND warned_at <= :second";
		each(toWarn, now.minus(UNUSED).plus(NOTICE), now, this::warn);
		each(toDelete, now.minus(UNUSED), now.minus(NOTICE), user -> close(user, true));
	}

	/** One transaction each, so that one failure doesn't stop the rest. It is tried again an hour later. */
	private void each(String condition, OffsetDateTime first, OffsetDateTime second, java.util.function.Consumer<User> task) {
		List<Long> ids = db.sql("SELECT id FROM users WHERE " + condition.replace(":second", "CAST(:second AS timestamptz)")
				+ " ORDER BY last_seen_at LIMIT " + BATCH).param("first", first).param("second", second).query(Long.class).list();
		for (long id : ids) {
			try {
				transaction.executeWithoutResult(tx ->
					// Asked again with the row locked: they may have come back this very moment
					db.sql("SELECT id FROM users WHERE id = :id AND " + condition + " FOR UPDATE").param("id", id)
						.param("first", first).param("second", second).query(Long.class).optional()
						.ifPresent(still -> task.accept(auth.signedIn(still))));
			}
			catch (RuntimeException ex) {
				log.error("Unused account {} could not be handled; trying again later", id, ex);
			}
		}
	}

	private void warn(User user) {
		boolean sent = mail.send(new Letter(user.email(), "Your LaunchKit account will be deleted in 7 days",
				"Nobody has signed in to your LaunchKit account for a while. Accounts that aren't used for 30 days are deleted with "
						+ "their data. To keep yours, sign in within 7 days. To let it go, do nothing.",
				publicUrl + "/login"), null);
		if (sent) {
			db.sql("UPDATE users SET warned_at = :now WHERE id = :id").param("now", now()).param("id", user.id()).update();
		}
	}

	/**
	 * Called with the person's row locked, so they can't join or make a workspace meanwhile. Every workspace
	 * stays locked until the end, so nothing can change between the checks and the deletion.
	 *
	 * @param handOver whether a workspace that would lose its only owner gets a new one; if not, that is refused
	 */
	private void close(User user, boolean handOver) {
		access.identify(user.id());
		List<UUID> mine = db.sql("SELECT workspace_id FROM memberships WHERE user_id = :user ORDER BY workspace_id")
			.param("user", user.id()).query(UUID.class).list();
		List<UUID> alone = new ArrayList<>();
		List<String> ownerless = new ArrayList<>();
		for (UUID workspace : mine) {
			access.open(workspace);
			access.lock(workspace);
			if (others(workspace, user, "") == 0) {
				alone.add(workspace);
				continue;
			}
			if (others(workspace, user, "AND role = 'OWNER'") == 0) {
				if (!handOver) {
					ownerless.add(db.sql("SELECT name FROM workspaces WHERE id = :id").param("id", workspace).query(String.class).single());
					continue;
				}
				handOver(workspace, user);
			}
			db.sql("DELETE FROM memberships WHERE workspace_id = :workspace AND user_id = :user").param("workspace", workspace)
				.param("user", user.id()).update();
			activity.addAbout(workspace, user.id(), Action.MEMBER_LEFT, user.id(), null);
		}
		if (!ownerless.isEmpty()) {
			throw new ApiProblemException(HttpStatus.CONFLICT, "Last owner", "Other people still use " + String.join(", ", ownerless)
					+ ", and you are the only owner. Make someone else an owner or delete it first.");
		}
		// Stripe last, when nothing else can fail
		for (UUID workspace : alone) {
			access.open(workspace);
			billing.close(workspace);
			db.sql("DELETE FROM workspaces WHERE id = :id").param("id", workspace).update();
		}
		db.sql("DELETE FROM email_links WHERE email = :email").param("email", user.email()).update();
		db.sql("DELETE FROM users WHERE id = :id").param("id", user.id()).update(); // and their sessions
	}

	private int others(UUID workspace, User user, String condition) {
		return db.sql("SELECT count(*) FROM memberships WHERE workspace_id = :workspace AND user_id <> :user " + condition)
			.param("workspace", workspace).param("user", user.id()).query(Integer.class).single();
	}

	/** To the admin who has been there longest, or else the member. */
	private void handOver(UUID workspace, User from) {
		long next = db.sql("""
				SELECT user_id FROM memberships WHERE workspace_id = :workspace AND user_id <> :user
				ORDER BY role = 'ADMIN' DESC, joined_at, user_id LIMIT 1""").param("workspace", workspace)
			.param("user", from.id()).query(Long.class).single();
		db.sql("UPDATE memberships SET role = 'OWNER' WHERE workspace_id = :workspace AND user_id = :user")
			.param("workspace", workspace).param("user", next).update();
		activity.addAbout(workspace, from.id(), Action.ROLE_CHANGED, next, Role.OWNER);
	}

	private OffsetDateTime now() {
		return clock.instant().atOffset(ZoneOffset.UTC);
	}

}
