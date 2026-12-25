package dev.ikechi.launchkit.plan;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import dev.ikechi.launchkit.web.ApiProblemException;
import dev.ikechi.launchkit.workspace.Role;
import dev.ikechi.launchkit.workspace.WorkspaceAccess;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Which plan a workspace is on, and whether it has room for more. A smaller plan never removes anything:
 * a workspace over its limit keeps what it has and can't add more.
 *
 * <p>The {@code checkRoom} methods must be called with the workspace locked
 * ({@link WorkspaceAccess#enterAlone}), so that two requests can't both take the last place.
 */
@Service
public class Plans {

	private final JdbcClient db;

	private final WorkspaceAccess access;

	private final Payments payments;

	Plans(JdbcClient db, WorkspaceAccess access, Payments payments) {
		this.db = db;
		this.access = access;
		this.payments = payments;
	}

	/** @param people the most allowed, or null for no limit; the same for projects */
	public record Offer(Plan plan, String name, int dollarsAMonth, Integer people, Integer projects) {
	}

	/** @param ending the plan goes back to Free on that day instead of renewing */
	public record Paid(OffsetDateTime renewsAt, boolean ending, boolean pastDue) {
	}

	/**
	 * @param invites unanswered and not expired; each holds a place
	 * @param paid the subscription, or null without one
	 * @param canPay false if payments aren't set up, so the plan can't change
	 */
	public record Usage(Plan plan, int members, int invites, int projects, Paid paid, boolean canPay, List<Offer> offers) {
	}

	@Transactional(readOnly = true)
	public Usage usage(long userId, UUID workspace) {
		access.enter(userId, workspace, Role.MEMBER);
		return new Usage(planOf(workspace), members(workspace), invites(workspace, null), projects(workspace),
				paid(workspace), payments.ready(), Arrays.stream(Plan.values())
					.map(plan -> new Offer(plan, plan.label(), plan.dollarsAMonth(), plan.people(), plan.projects()))
					.toList());
	}

	/** Called with the workspace locked. @return false if it was on that plan already */
	@Transactional(propagation = Propagation.MANDATORY)
	boolean set(UUID workspace, Plan plan) {
		return db.sql("UPDATE workspaces SET plan = :plan WHERE id = :workspace AND plan <> :plan").param("plan", plan.name())
			.param("workspace", workspace).update() == 1;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void checkRoomForProject(UUID workspace) {
		Plan plan = planOf(workspace);
		if (plan.projects() != null && projects(workspace) >= plan.projects()) {
			throw full("The %s plan allows %d projects.".formatted(plan.label(), plan.projects()));
		}
	}

	/** @param invite the one being sent again, which doesn't count against itself, or null for a new one */
	@Transactional(propagation = Propagation.MANDATORY)
	public void checkRoomForInvite(UUID workspace, UUID invite) {
		Plan plan = planOf(workspace);
		if (plan.people() != null && members(workspace) + invites(workspace, invite) >= plan.people()) {
			throw full("The %s plan allows %d people, counting unanswered invites.".formatted(plan.label(), plan.people()));
		}
	}

	/** An invite may have been sent on a bigger plan. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void checkRoomToJoin(UUID workspace) {
		Plan plan = planOf(workspace);
		if (plan.people() != null && members(workspace) >= plan.people()) {
			throw new ApiProblemException(HttpStatus.CONFLICT, "Workspace full",
					"This workspace has no room on its plan. Ask an owner to make room, then open the link again.");
		}
	}

	private Plan planOf(UUID workspace) {
		return db.sql("SELECT plan FROM workspaces WHERE id = :workspace").param("workspace", workspace).query(Plan.class)
			.single();
	}

	private Paid paid(UUID workspace) {
		return db.sql("SELECT renews_at, ending, past_due FROM billing WHERE workspace_id = :workspace AND subscription_id IS NOT NULL")
			.param("workspace", workspace).query(Paid.class).optional().orElse(null);
	}

	private int members(UUID workspace) {
		return count("SELECT count(*) FROM memberships WHERE workspace_id = :workspace", workspace);
	}

	private int projects(UUID workspace) {
		return count("SELECT count(*) FROM projects WHERE workspace_id = :workspace", workspace);
	}

	private int invites(UUID workspace, UUID except) {
		return db.sql("""
				SELECT count(*) FROM invites WHERE workspace_id = :workspace AND expires_at > now()
				AND id IS DISTINCT FROM CAST(:except AS uuid)""").param("workspace", workspace).param("except", except)
			.query(Integer.class).single();
	}

	private int count(String sql, UUID workspace) {
		return db.sql(sql).param("workspace", workspace).query(Integer.class).single();
	}

	private static ApiProblemException full(String detail) {
		return new ApiProblemException(HttpStatus.CONFLICT, "Plan limit reached", detail + " An owner can choose a bigger one under Plan.");
	}

}
