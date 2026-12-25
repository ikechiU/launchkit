package dev.ikechi.launchkit.demo;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import dev.ikechi.launchkit.activity.Activity.Action;
import dev.ikechi.launchkit.auth.AuthService;
import dev.ikechi.launchkit.auth.AuthService.Session;
import dev.ikechi.launchkit.invite.Invites;
import dev.ikechi.launchkit.plan.Billing;
import dev.ikechi.launchkit.user.User;
import dev.ikechi.launchkit.user.Users;
import dev.ikechi.launchkit.web.ApiProblemException;
import dev.ikechi.launchkit.workspace.Role;
import dev.ikechi.launchkit.workspace.WorkspaceAccess;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A private demo for each visitor, already filled in, with three people to look through the eyes of.
 * The people are ordinary users without a password, so the same rules apply to them as to everyone.
 */
@Service
public class Demos {

	private static final Logger log = LoggerFactory.getLogger(Demos.class);

	static final Duration LIFETIME = Duration.ofHours(48);

	/** At the same time, so that a robot can't fill the disk. */
	static final int MOST = 300;

	private final JdbcClient db;

	private final TransactionTemplate transaction;

	private final Users users;

	private final AuthService auth;

	private final WorkspaceAccess access;

	private final Invites invites;

	private final Billing billing;

	private final Clock clock;

	Demos(JdbcClient db, TransactionTemplate transaction, Users users, AuthService auth, WorkspaceAccess access,
			Invites invites, Billing billing, Clock clock) {
		this.db = db;
		this.transaction = transaction;
		this.users = users;
		this.auth = auth;
		this.access = access;
		this.invites = invites;
		this.billing = billing;
		this.clock = clock;
	}

	/** @param role what they started as */
	public record Person(long id, String name, Role role) {
	}

	public record Demo(OffsetDateTime expiresAt, List<Person> people) {
	}

	/** Builds a new demo and signs the visitor in as its owner. */
	@Transactional
	public Session start() {
		if (db.sql("SELECT count(*) FROM demos").query(Integer.class).single() >= MOST) {
			throw new ApiProblemException(HttpStatus.SERVICE_UNAVAILABLE, "Too many demos", "Many people are trying the demo right now. Try again later.");
		}
		UUID demo = UUID.randomUUID();
		db.sql("INSERT INTO demos (id, expires_at) VALUES (:id, :expires)").param("id", demo)
			.param("expires", now().plus(LIFETIME)).update();
		String tag = demo.toString().substring(0, 8);
		User olivia = users.addToDemo(demo, Role.OWNER.name(), "olivia." + tag + "@example.com", "Olivia Hart");
		User adam = users.addToDemo(demo, Role.ADMIN.name(), "adam." + tag + "@example.com", "Adam Chen");
		User mia = users.addToDemo(demo, Role.MEMBER.name(), "mia." + tag + "@example.com", "Mia Torres");

		// Mia's own place, where Olivia is only a member: roles belong to a workspace, not to a person
		UUID cafe = workspace(demo, "Northside Café", mia, 20);
		join(cafe, olivia, Role.MEMBER, 18);
		project(cafe, mia, "Summer menu", 15);

		UUID studio = workspace(demo, "Harbour Studio", olivia, 12);
		project(studio, olivia, "Website relaunch", 12);
		log(studio, olivia, Action.INVITE_SENT, null, adam.email(), Role.ADMIN, 11);
		join(studio, adam, Role.ADMIN, 11);
		log(studio, adam, Action.INVITE_SENT, null, mia.email(), Role.MEMBER, 10);
		join(studio, mia, Role.MEMBER, 9);
		project(studio, adam, "Spring campaign", 4);
		invites.send(olivia.id(), studio, "sam." + tag + "@example.com", Role.MEMBER);
		return auth.sessionFor(olivia);
	}

	/** Makes the visitor the person an invite in their demo was written to. */
	@Transactional
	public Session join(String token) {
		Invites.DemoGuest guest = invites.demoGuest(token);
		User user = users.inDemo(guest.demo(), guest.email())
			.orElseGet(() -> users.addToDemo(guest.demo(), guest.role().name(), guest.email(), nameFrom(guest.email())));
		invites.accept(user.id(), token);
		return auth.sessionFor(user);
	}

	/** sam.1234@example.com is Sam. */
	private static String nameFrom(String email) {
		String first = email.split("[^\\p{L}]", 2)[0];
		return first.isEmpty() ? "Guest" : first.substring(0, 1).toUpperCase() + first.substring(1);
	}

	/** The demo this person belongs to. */
	@Transactional(readOnly = true)
	public Demo of(long userId) {
		UUID demo = auth.signedIn(userId).demoId();
		if (demo == null) {
			throw new ApiProblemException(HttpStatus.NOT_FOUND, "Not a demo", "This account isn't part of a demo.");
		}
		return new Demo(
				db.sql("SELECT expires_at FROM demos WHERE id = :id").param("id", demo).query(OffsetDateTime.class).single(),
				db.sql("SELECT id, full_name AS name, demo_role AS role FROM users WHERE demo_id = :id ORDER BY id")
					.param("id", demo).query(Person.class).list());
	}

	@Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT15M")
	public void deleteExpired() {
		List<UUID> expired = db.sql("SELECT id FROM demos WHERE expires_at <= :now").param("now", now()).query(UUID.class).list();
		for (UUID demo : expired) {
			try {
				delete(demo);
			}
			catch (RuntimeException ex) {
				log.error("Demo {} could not be deleted; trying again later", demo, ex);
			}
		}
	}

	/** One transaction for each workspace, so that a failure at Stripe doesn't undo those already done. */
	private void delete(UUID demo) {
		List<UUID> workspaces = transaction.execute(tx -> {
			access.nameDemo(demo);
			return db.sql("SELECT id FROM workspaces WHERE demo_id = :demo").param("demo", demo).query(UUID.class).list();
		});
		for (UUID workspace : workspaces) {
			transaction.executeWithoutResult(tx -> {
				access.open(workspace);
				access.lock(workspace);
				billing.close(workspace);
				db.sql("DELETE FROM workspaces WHERE id = :id").param("id", workspace).update();
			});
		}
		db.sql("DELETE FROM demos WHERE id = :id").param("id", demo).update(); // and its people with it
	}

	private UUID workspace(UUID demo, String name, User owner, int daysAgo) {
		UUID id = UUID.randomUUID();
		access.open(id);
		db.sql("INSERT INTO workspaces (id, name, created_at, demo_id) VALUES (:id, :name, :at, :demo)").param("id", id)
			.param("name", name).param("at", ago(daysAgo)).param("demo", demo).update();
		member(id, owner, Role.OWNER, daysAgo);
		log(id, owner, Action.WORKSPACE_CREATED, null, name, null, daysAgo);
		return id;
	}

	private void join(UUID workspace, User user, Role role, int daysAgo) {
		member(workspace, user, role, daysAgo);
		log(workspace, user, Action.MEMBER_JOINED, user.id(), null, role, daysAgo);
	}

	private void member(UUID workspace, User user, Role role, int daysAgo) {
		db.sql("INSERT INTO memberships (workspace_id, user_id, role, joined_at) VALUES (:workspace, :user, :role, :at)")
			.param("workspace", workspace).param("user", user.id()).param("role", role.name()).param("at", ago(daysAgo)).update();
	}

	private void project(UUID workspace, User by, String name, int daysAgo) {
		db.sql("INSERT INTO projects (id, workspace_id, name, created_by, created_at) VALUES (:id, :workspace, :name, :user, :at)")
			.param("id", UUID.randomUUID()).param("workspace", workspace).param("name", name).param("user", by.id())
			.param("at", ago(daysAgo)).update();
		log(workspace, by, Action.PROJECT_ADDED, null, name, null, daysAgo);
	}

	private void log(UUID workspace, User by, Action action, Long person, String subject, Role role, int daysAgo) {
		db.sql("""
				INSERT INTO activity (workspace_id, actor_id, action, person_id, subject, detail, at)
				VALUES (:workspace, :actor, :action, :person, :subject, :role, :at)""")
			.param("workspace", workspace).param("actor", by.id()).param("action", action.name()).param("person", person)
			.param("subject", subject).param("role", role == null ? null : role.name()).param("at", ago(daysAgo)).update();
	}

	private OffsetDateTime ago(int days) {
		return now().minusDays(days);
	}

	private OffsetDateTime now() {
		return clock.instant().atOffset(ZoneOffset.UTC);
	}

}
