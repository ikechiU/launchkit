package dev.ikechi.launchkit.activity;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import dev.ikechi.launchkit.workspace.Role;
import dev.ikechi.launchkit.workspace.WorkspaceAccess;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Who did what in a workspace. Entries are written with the change itself, so neither exists without the other. */
@Service
public class Activity {

	private static final int PAGE = 50;

	private final JdbcClient db;

	private final WorkspaceAccess access;

	Activity(JdbcClient db, WorkspaceAccess access) {
		this.db = db;
		this.access = access;
	}

	public enum Action {

		WORKSPACE_CREATED, WORKSPACE_RENAMED, PROJECT_ADDED, PROJECT_RENAMED, PROJECT_DELETED, INVITE_SENT, INVITE_RESENT,
		INVITE_CANCELLED, MEMBER_JOINED, ROLE_CHANGED, MEMBER_REMOVED, MEMBER_LEFT,
		PLAN_CHANGED, PLAN_CANCELLED, PLAN_KEPT

	}

	/**
	 * @param actor who did it, or null if their account is gone or it came from Stripe
	 * @param person who it was done to, if anyone
	 * @param subject a project, workspace, plan or email address
	 * @param role the role given
	 */
	public record Entry(long id, String actor, Action action, String person, String subject, Role role, OffsetDateTime at) {
	}

	/** Something done to a thing: a project, the workspace, or an invited address. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void add(UUID workspace, Long actor, Action action, String subject, Role role) {
		insert(workspace, actor, action, null, subject, role);
	}

	/** Something done to a person. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void addAbout(UUID workspace, long actor, Action action, long person, Role role) {
		insert(workspace, actor, action, person, null, role);
	}

	private void insert(UUID workspace, Long actor, Action action, Long person, String subject, Role role) {
		db.sql("""
				INSERT INTO activity (workspace_id, actor_id, action, person_id, subject, detail)
				VALUES (:workspace, :actor, :action, :person, :subject, :role)""")
			.param("workspace", workspace).param("actor", actor).param("action", action.name()).param("person", person)
			.param("subject", subject).param("role", role == null ? null : role.name()).update();
	}

	/** Newest first, {@value #PAGE} at a time. @param before the last id already seen, or null to start */
	@Transactional(readOnly = true)
	public List<Entry> list(long userId, UUID workspace, Long before) {
		access.enter(userId, workspace, Role.ADMIN);
		return db.sql("""
				SELECT a.id, actor.full_name AS actor, a.action, person.full_name AS person, a.subject, a.detail AS role, a.at
				FROM activity a LEFT JOIN users actor ON actor.id = a.actor_id LEFT JOIN users person ON person.id = a.person_id
				WHERE a.workspace_id = :workspace AND a.id < :before ORDER BY a.id DESC LIMIT :page""")
			.param("workspace", workspace).param("before", before == null ? Long.MAX_VALUE : before).param("page", PAGE)
			.query(Entry.class).list();
	}

}
