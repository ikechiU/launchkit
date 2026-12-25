package dev.ikechi.launchkit.invite;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import dev.ikechi.launchkit.activity.Activity;
import dev.ikechi.launchkit.activity.Activity.Action;
import dev.ikechi.launchkit.auth.AuthService;
import dev.ikechi.launchkit.auth.AuthService.Session;
import dev.ikechi.launchkit.auth.Secrets;
import dev.ikechi.launchkit.mail.Letter;
import dev.ikechi.launchkit.mail.Mail;
import dev.ikechi.launchkit.plan.Plans;
import dev.ikechi.launchkit.user.User;
import dev.ikechi.launchkit.web.ApiProblemException;
import dev.ikechi.launchkit.workspace.Role;
import dev.ikechi.launchkit.workspace.WorkspaceAccess;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Invites by email. The link holds a random token that works once, for one address, until it expires or
 * is replaced by sending the invite again.
 */
@Service
public class Invites {

	static final Duration LIFETIME = Duration.ofDays(7);

	/** For one workspace, counting repeats, so the application can't be used to pester people. */
	static final int MOST_A_DAY = 20;

	private final JdbcClient db;

	private final WorkspaceAccess access;

	private final Activity activity;

	private final Plans plans;

	private final Emails emails;

	private final Mail mail;

	private final AuthService auth;

	private final Clock clock;

	private final String publicUrl;

	Invites(JdbcClient db, WorkspaceAccess access, Activity activity, Plans plans, Emails emails, Mail mail, AuthService auth, Clock clock,
			@Value("${app.public-url}") String publicUrl) {
		this.db = db;
		this.access = access;
		this.activity = activity;
		this.plans = plans;
		this.emails = emails;
		this.mail = mail;
		this.auth = auth;
		this.clock = clock;
		this.publicUrl = publicUrl;
	}

	/** @param invitedBy a name, or null if that person's account is gone */
	public record Invite(UUID id, String email, Role role, String invitedBy, OffsetDateTime sentAt, OffsetDateTime expiresAt) {
	}

	/** What someone sees when they open the link. @param demo whether it leads into a visitor's demo */
	public record Preview(String workspace, String email, Role role, String invitedBy, boolean demo) {
	}

	private record Held(UUID id, UUID workspaceId, String email, Role role, String invitedBy, OffsetDateTime expiresAt) {
	}

	@Transactional(readOnly = true)
	public List<Invite> pending(long userId, UUID workspace) {
		access.enter(userId, workspace, Role.ADMIN);
		return db.sql("""
				SELECT i.id, i.email, i.role, u.full_name AS invited_by, i.sent_at, i.expires_at
				FROM invites i LEFT JOIN users u ON u.id = i.invited_by
				WHERE i.workspace_id = :workspace ORDER BY i.sent_at DESC, i.id""").param("workspace", workspace)
			.query(Invite.class).list();
	}

	@Transactional
	public void send(long userId, UUID workspace, String address, Role role) {
		if (role == Role.OWNER) {
			throw problem(HttpStatus.BAD_REQUEST, "Not allowed", "Invite them as a member or admin. An owner can promote them later.");
		}
		access.enterAlone(userId, workspace, Role.ADMIN);
		String email = User.normalizeEmail(address);
		if (exists("SELECT EXISTS (SELECT 1 FROM memberships m JOIN users u ON u.id = m.user_id "
				+ "WHERE m.workspace_id = :workspace AND u.email = :email)", workspace, email)) {
			throw problem(HttpStatus.CONFLICT, "Already here", "That person is already in this workspace.");
		}
		if (exists("SELECT EXISTS (SELECT 1 FROM invites WHERE workspace_id = :workspace AND email = :email)", workspace,
				email)) {
			throw problem(HttpStatus.CONFLICT, "Already invited", "That address already has an invite. Send it again from the list.");
		}
		plans.checkRoomForInvite(workspace, null);
		checkDailyLimit(workspace);
		String token = Secrets.create();
		OffsetDateTime now = now();
		db.sql("""
				INSERT INTO invites (id, workspace_id, email, role, token_hash, invited_by, sent_at, expires_at)
				VALUES (:id, :workspace, :email, :role, :hash, :user, :now, :expires)""")
			.param("id", UUID.randomUUID()).param("workspace", workspace).param("email", email).param("role", role.name())
			.param("hash", Secrets.hash(token)).param("user", userId).param("now", now).param("expires", now.plus(LIFETIME))
			.update();
		email(userId, workspace, email, role, token);
		activity.add(workspace, userId, Action.INVITE_SENT, email, role);
	}

	/** Sends a new link. The old one stops working. */
	@Transactional
	public void sendAgain(long userId, UUID workspace, UUID invite) {
		access.enterAlone(userId, workspace, Role.ADMIN);
		Invite current = invite(workspace, invite);
		plans.checkRoomForInvite(workspace, invite);
		checkDailyLimit(workspace);
		String token = Secrets.create();
		OffsetDateTime now = now();
		db.sql("""
				UPDATE invites SET token_hash = :hash, invited_by = :user, sent_at = :now, expires_at = :expires
				WHERE id = :id AND workspace_id = :workspace""")
			.param("hash", Secrets.hash(token)).param("user", userId).param("now", now).param("expires", now.plus(LIFETIME))
			.param("id", invite).param("workspace", workspace).update();
		email(userId, workspace, current.email(), current.role(), token);
		activity.add(workspace, userId, Action.INVITE_RESENT, current.email(), current.role());
	}

	@Transactional
	public void cancel(long userId, UUID workspace, UUID invite) {
		access.enterAlone(userId, workspace, Role.ADMIN);
		Invite current = invite(workspace, invite);
		delete(workspace, invite);
		activity.add(workspace, userId, Action.INVITE_CANCELLED, current.email(), null);
	}

	@Transactional(readOnly = true)
	public Preview preview(String token) {
		Held invite = held(token);
		access.open(invite.workspaceId());
		String workspace = db.sql("SELECT name FROM workspaces WHERE id = :id").param("id", invite.workspaceId())
			.query(String.class).single();
		return new Preview(workspace, invite.email(), invite.role(), invite.invitedBy(), demoOf(invite.workspaceId()) != null);
	}

	/** @return the workspace the person now belongs to */
	@Transactional
	public UUID accept(long userId, String token) {
		UUID workspace = held(token).workspaceId();
		access.open(workspace);
		access.lock(workspace);
		Held invite = held(token); // again: it may have been used, replaced or cancelled while waiting
		User guest = auth.signedIn(userId);
		if (!invite.email().equals(guest.email())) {
			throw problem(HttpStatus.FORBIDDEN, "Different address", "This invite is for " + invite.email() + ". Sign in with that address to accept it.");
		}
		if (!Objects.equals(guest.demoId(), demoOf(workspace))) {
			// A demo's people and workspaces are deleted together, so they don't mix with real ones
			throw problem(HttpStatus.FORBIDDEN, "Only a demo", "People in a demo and real accounts can't share a workspace.");
		}
		plans.checkRoomToJoin(workspace);
		db.sql("INSERT INTO memberships (workspace_id, user_id, role) VALUES (:workspace, :user, :role)")
			.param("workspace", workspace).param("user", userId).param("role", invite.role().name()).update();
		delete(workspace, invite.id());
		activity.addAbout(workspace, userId, Action.MEMBER_JOINED, userId, invite.role());
		return workspace;
	}

	/** Someone new, invited by email. Reading the invite proves the address is theirs, as a confirmation would. */
	@Transactional
	public Session signUp(String token, String fullName, String password) {
		Held invite = held(token);
		access.open(invite.workspaceId());
		if (demoOf(invite.workspaceId()) != null) {
			// This one was read on a page, not in an inbox
			throw problem(HttpStatus.FORBIDDEN, "Only a demo", "This invite is part of a demo.");
		}
		return auth.createAccount(invite.email(), fullName, password);
	}

	public record DemoGuest(UUID demo, String email, Role role) {
	}

	/** Who an invite inside a demo is for. */
	@Transactional
	public DemoGuest demoGuest(String token) {
		Held invite = held(token);
		access.open(invite.workspaceId());
		UUID demo = demoOf(invite.workspaceId());
		if (demo == null) {
			throw problem(HttpStatus.FORBIDDEN, "Not a demo", "This invite is real. Sign in or create an account to accept it.");
		}
		return new DemoGuest(demo, invite.email(), invite.role());
	}

	private UUID demoOf(UUID workspace) {
		return db.sql("SELECT demo_id FROM workspaces WHERE id = :id").param("id", workspace).query(UUID.class).optional().orElse(null);
	}

	private Held held(String token) {
		String hash = Secrets.hash(token);
		access.holdInvite(hash);
		Held invite = db.sql("""
				SELECT i.id, i.workspace_id, i.email, i.role, u.full_name AS invited_by, i.expires_at
				FROM invites i LEFT JOIN users u ON u.id = i.invited_by WHERE i.token_hash = :hash""").param("hash", hash)
			.query(Held.class).optional()
			.orElseThrow(() -> problem(HttpStatus.NOT_FOUND, "Invite not found", "This invite was already used, replaced by a newer one, or cancelled."));
		if (!now().isBefore(invite.expiresAt())) {
			throw problem(HttpStatus.GONE, "Invite expired", "This invite has expired. Ask for a new one.");
		}
		return invite;
	}

	private Invite invite(UUID workspace, UUID id) {
		return db.sql("""
				SELECT id, email, role, NULL AS invited_by, sent_at, expires_at FROM invites
				WHERE id = :id AND workspace_id = :workspace""").param("id", id).param("workspace", workspace)
			.query(Invite.class).optional()
			.orElseThrow(() -> problem(HttpStatus.NOT_FOUND, "Not found", "That invite was already accepted or cancelled."));
	}

	private void delete(UUID workspace, UUID id) {
		db.sql("DELETE FROM invites WHERE id = :id AND workspace_id = :workspace").param("id", id)
			.param("workspace", workspace).update();
	}

	private boolean exists(String sql, UUID workspace, String email) {
		return db.sql(sql).param("workspace", workspace).param("email", email).query(Boolean.class).single();
	}

	/** Called with the workspace locked, so the count can't be outrun. */
	private void checkDailyLimit(UUID workspace) {
		int sent = db.sql("""
				SELECT count(*) FROM activity WHERE workspace_id = :workspace
				AND action IN ('INVITE_SENT', 'INVITE_RESENT') AND at > :since""").param("workspace", workspace)
			.param("since", now().minusDays(1)).query(Integer.class).single();
		if (sent >= MOST_A_DAY) {
			throw problem(HttpStatus.TOO_MANY_REQUESTS, "Too many invites", "A workspace can send " + MOST_A_DAY + " invites a day. Try again tomorrow.");
		}
	}

	private void email(long userId, UUID workspace, String to, Role role, String token) {
		String from = auth.signedIn(userId).fullName();
		String name = db.sql("SELECT name FROM workspaces WHERE id = :id").param("id", workspace).query(String.class).single();
		// After the #, so the token never reaches a server's log or another site
		String link = publicUrl + "/invite#" + token;
		String text = "%s invited you to join %s as %s. The link works once, for %d days. If you weren't expecting this, ignore it.";
		String as = role == Role.ADMIN ? "an admin" : "a member";
		if (demoOf(workspace) != null) {
			emails.keep(workspace, to, "Join " + name + " on LaunchKit", text.formatted(from, name, as, LIFETIME.toDays()), link);
			return;
		}
		Letter letter = new Letter(to, "Join " + harmless(name) + " on LaunchKit",
				text.formatted(harmless(from), harmless(name), as, LIFETIME.toDays()), link);
		if (!mail.send(letter, userId)) {
			throw problem(HttpStatus.TOO_MANY_REQUESTS, "Too many emails", "You or this address reached today's limit. Try again tomorrow.");
		}
	}

	/** Names are chosen by strangers. In an email to someone else, they must not become a link or a header. */
	static String harmless(String name) {
		return name.replaceAll("\\p{Cntrl}+", " ").replaceAll("(?<=\\S)[.:/@\\\\。．](?=\\S)", " ");
	}

	private OffsetDateTime now() {
		return clock.instant().atOffset(ZoneOffset.UTC);
	}

	private static ApiProblemException problem(HttpStatus status, String title, String detail) {
		return new ApiProblemException(status, title, detail);
	}

}
