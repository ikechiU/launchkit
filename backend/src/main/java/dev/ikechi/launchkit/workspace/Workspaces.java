package dev.ikechi.launchkit.workspace;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import dev.ikechi.launchkit.activity.Activity;
import dev.ikechi.launchkit.activity.Activity.Action;
import dev.ikechi.launchkit.plan.Billing;
import dev.ikechi.launchkit.web.ApiProblemException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Workspaces {

	private final JdbcClient db;

	private final WorkspaceAccess access;

	private final Activity activity;

	private final Billing billing;

	Workspaces(JdbcClient db, WorkspaceAccess access, Activity activity, Billing billing) {
		this.db = db;
		this.access = access;
		this.activity = activity;
		this.billing = billing;
	}

	/** @param role the role of the person asking */
	public record Workspace(UUID id, String name, Role role) {
	}

	public record Member(long userId, String fullName, String email, Role role, OffsetDateTime joinedAt) {
	}

	@Transactional
	public Workspace create(long userId, String name) {
		UUID id = UUID.randomUUID();
		access.identify(userId);
		access.open(id);
		// One made in a demo goes when the demo does
		int made = db.sql("INSERT INTO workspaces (id, name, demo_id) SELECT :id, :name, demo_id FROM users WHERE id = :user").param("id", id)
			.param("name", name.trim()).param("user", userId).update();
		if (made == 0) {
			throw new ApiProblemException(HttpStatus.UNAUTHORIZED, "Not signed in", "This account was deleted.");
		}
		db.sql("INSERT INTO memberships (workspace_id, user_id, role) VALUES (:id, :user, 'OWNER')").param("id", id)
			.param("user", userId).update();
		activity.add(id, userId, Action.WORKSPACE_CREATED, name.trim(), null);
		return new Workspace(id, name.trim(), Role.OWNER);
	}

	@Transactional(readOnly = true)
	public List<Workspace> of(long userId) {
		access.identify(userId);
		return db.sql("""
				SELECT w.id, w.name, m.role FROM memberships m JOIN workspaces w ON w.id = m.workspace_id
				WHERE m.user_id = :user ORDER BY lower(w.name), w.id""").param("user", userId).query(Workspace.class)
			.list();
	}

	@Transactional
	public Workspace rename(long userId, UUID id, String name) {
		Role role = access.enter(userId, id, Role.ADMIN);
		db.sql("UPDATE workspaces SET name = :name WHERE id = :id").param("name", name.trim()).param("id", id).update();
		activity.add(id, userId, Action.WORKSPACE_RENAMED, name.trim(), null);
		return new Workspace(id, name.trim(), role);
	}

	@Transactional
	public void delete(long userId, UUID id) {
		access.enterAlone(userId, id, Role.OWNER);
		billing.close(id);
		db.sql("DELETE FROM workspaces WHERE id = :id").param("id", id).update();
	}

	@Transactional(readOnly = true)
	public List<Member> members(long userId, UUID id) {
		access.enter(userId, id, Role.MEMBER);
		return db.sql("""
				SELECT u.id AS user_id, u.full_name, u.email, m.role, m.joined_at
				FROM memberships m JOIN users u ON u.id = m.user_id
				WHERE m.workspace_id = :id ORDER BY m.joined_at, u.id""").param("id", id).query(Member.class).list();
	}

	@Transactional
	public void changeRole(long userId, UUID id, long memberId, Role to) {
		Role mine = access.enterAlone(userId, id, Role.ADMIN);
		Role from = roleOf(id, memberId);
		if ((from == Role.OWNER || to == Role.OWNER) && mine != Role.OWNER) {
			throw WorkspaceAccess.notAllowed("Only an owner can add or change owners.");
		}
		if (from == Role.OWNER && to != Role.OWNER) {
			keepAnOwner(id);
		}
		db.sql("UPDATE memberships SET role = :role WHERE workspace_id = :id AND user_id = :member")
			.param("role", to.name()).param("id", id).param("member", memberId).update();
		if (from != to) {
			activity.addAbout(id, userId, Action.ROLE_CHANGED, memberId, to);
		}
	}

	/** Removes someone, or lets a person leave. */
	@Transactional
	public void remove(long userId, UUID id, long memberId) {
		boolean leaving = userId == memberId;
		Role mine = access.enterAlone(userId, id, leaving ? Role.MEMBER : Role.ADMIN);
		Role theirs = roleOf(id, memberId);
		if (theirs == Role.OWNER) {
			if (mine != Role.OWNER) {
				throw WorkspaceAccess.notAllowed("Only an owner can remove an owner.");
			}
			keepAnOwner(id);
		}
		db.sql("DELETE FROM memberships WHERE workspace_id = :id AND user_id = :member").param("id", id)
			.param("member", memberId).update();
		activity.addAbout(id, userId, leaving ? Action.MEMBER_LEFT : Action.MEMBER_REMOVED, memberId, null);
	}

	private Role roleOf(UUID id, long memberId) {
		return db.sql("SELECT role FROM memberships WHERE workspace_id = :id AND user_id = :member").param("id", id)
			.param("member", memberId).query(Role.class).optional()
			.orElseThrow(() -> new ApiProblemException(HttpStatus.NOT_FOUND, "Not found", "That person isn't in this workspace."));
	}

	/** Called with the workspace locked, so two owners can't step down at the same moment. */
	private void keepAnOwner(UUID id) {
		int owners = db.sql("SELECT count(*) FROM memberships WHERE workspace_id = :id AND role = 'OWNER'").param("id", id)
			.query(Integer.class).single();
		if (owners < 2) {
			throw new ApiProblemException(HttpStatus.CONFLICT, "Last owner",
					"A workspace needs an owner. Make someone else an owner first.");
		}
	}

}
