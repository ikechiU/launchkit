package dev.ikechi.launchkit.workspace;

import java.util.Optional;
import java.util.UUID;

import dev.ikechi.launchkit.web.ApiProblemException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The only way into a workspace. It checks that the person belongs there with a high enough role, then
 * tells Postgres which workspace this transaction is about. Until that is done, row-level security hides
 * every workspace's data (see V2__workspaces.sql).
 */
@Component
public class WorkspaceAccess {

	private final JdbcClient db;

	WorkspaceAccess(JdbcClient db) {
		this.db = db;
	}

	/**
	 * @return the person's role
	 * @throws ApiProblemException 404 if they don't belong to the workspace, the same as if it did not
	 * exist, or 403 if their role is not enough
	 */
	public Role enter(long userId, UUID workspaceId, Role needed) {
		identify(userId);
		Role role = role(userId, workspaceId).orElseThrow(WorkspaceAccess::notFound);
		if (!role.atLeast(needed)) {
			throw notAllowed("Your role in this workspace doesn't allow that.");
		}
		open(workspaceId);
		return role;
	}

	/**
	 * The same, for changes that must happen one at a time in a workspace. The role is read again once the
	 * lock is held, in case the change that was ahead in the queue was to this person's role.
	 */
	public Role enterAlone(long userId, UUID workspaceId, Role needed) {
		enter(userId, workspaceId, needed);
		lock(workspaceId);
		return enter(userId, workspaceId, needed);
	}

	/** Lets this transaction list the person's own workspaces, and nothing inside them. */
	public void identify(long userId) {
		set("app.user_id", String.valueOf(userId));
	}

	/**
	 * Goes in without asking who it is. Only for where there is no member to ask about: a workspace being
	 * created, one whose invite was just read, one Stripe named, or a demo being deleted.
	 */
	public void open(UUID workspaceId) {
		set("app.workspace_id", workspaceId.toString());
	}

	/** Makes this transaction wait its turn in a workspace it has already entered. */
	public void lock(UUID workspaceId) {
		db.sql("SELECT id FROM workspaces WHERE id = :id FOR UPDATE").param("id", workspaceId).query(UUID.class)
			.optional().orElseThrow(WorkspaceAccess::notFound);
	}

	/** Lets this transaction read the one invite whose link the person holds. */
	public void holdInvite(String tokenHash) {
		set("app.invite_token", tokenHash);
	}

	/** Lets this transaction find the one workspace that pays as this customer, after Stripe's signature was checked. */
	public void nameCustomer(String customer) {
		set("app.stripe_customer", customer);
	}

	/** Lets this transaction list the workspaces of one demo, and nothing inside them. */
	public void nameDemo(UUID demo) {
		set("app.demo_id", demo.toString());
	}

	private Optional<Role> role(long userId, UUID workspaceId) {
		return db.sql("SELECT role FROM memberships WHERE workspace_id = :workspace AND user_id = :user")
			.param("workspace", workspaceId).param("user", userId).query(Role.class).optional();
	}

	/** Lasts until the transaction ends, so nothing is left behind on the pooled connection. */
	private void set(String name, String value) {
		if (!TransactionSynchronizationManager.isActualTransactionActive()) {
			throw new IllegalStateException("Workspace access needs a transaction");
		}
		db.sql("SELECT set_config(:name, :value, true)").param("name", name).param("value", value).query(String.class)
			.single();
	}

	static ApiProblemException notFound() {
		return new ApiProblemException(HttpStatus.NOT_FOUND, "Not found", "There is no such workspace, or you don't belong to it.");
	}

	static ApiProblemException notAllowed(String detail) {
		return new ApiProblemException(HttpStatus.FORBIDDEN, "Not allowed", detail);
	}

}
