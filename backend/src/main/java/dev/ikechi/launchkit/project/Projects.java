package dev.ikechi.launchkit.project;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import dev.ikechi.launchkit.activity.Activity;
import dev.ikechi.launchkit.activity.Activity.Action;
import dev.ikechi.launchkit.plan.Plans;
import dev.ikechi.launchkit.web.ApiProblemException;
import dev.ikechi.launchkit.workspace.Role;
import dev.ikechi.launchkit.workspace.WorkspaceAccess;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The example feature, to be replaced by a real product. It shows how to add a table that workspaces own. */
@Service
public class Projects {

	private static final String SELECT = """
			SELECT p.id, p.name, u.full_name AS created_by, p.created_at
			FROM projects p LEFT JOIN users u ON u.id = p.created_by WHERE p.workspace_id = :workspace""";

	private final JdbcClient db;

	private final WorkspaceAccess access;

	private final Activity activity;

	private final Plans plans;

	Projects(JdbcClient db, WorkspaceAccess access, Activity activity, Plans plans) {
		this.db = db;
		this.access = access;
		this.activity = activity;
		this.plans = plans;
	}

	/** @param createdBy a name, or null if that person's account is gone */
	public record Project(UUID id, String name, String createdBy, OffsetDateTime createdAt) {
	}

	@Transactional(readOnly = true)
	public List<Project> list(long userId, UUID workspace) {
		access.enter(userId, workspace, Role.MEMBER);
		return db.sql(SELECT + " ORDER BY p.created_at DESC, p.id").param("workspace", workspace).query(Project.class).list();
	}

	@Transactional
	public Project create(long userId, UUID workspace, String name) {
		access.enterAlone(userId, workspace, Role.MEMBER);
		plans.checkRoomForProject(workspace);
		UUID id = UUID.randomUUID();
		db.sql("INSERT INTO projects (id, workspace_id, name, created_by) VALUES (:id, :workspace, :name, :user)")
			.param("id", id).param("workspace", workspace).param("name", name.trim()).param("user", userId).update();
		activity.add(workspace, userId, Action.PROJECT_ADDED, name.trim(), null);
		return db.sql(SELECT + " AND p.id = :id").param("workspace", workspace).param("id", id).query(Project.class).single();
	}

	@Transactional
	public void rename(long userId, UUID workspace, UUID id, String name) {
		access.enter(userId, workspace, Role.MEMBER);
		found(db.sql("UPDATE projects SET name = :name WHERE id = :id AND workspace_id = :workspace")
			.param("name", name.trim()).param("id", id).param("workspace", workspace).update());
		activity.add(workspace, userId, Action.PROJECT_RENAMED, name.trim(), null);
	}

	@Transactional
	public void delete(long userId, UUID workspace, UUID id) {
		access.enter(userId, workspace, Role.MEMBER);
		String name = db.sql("DELETE FROM projects WHERE id = :id AND workspace_id = :workspace RETURNING name").param("id", id)
			.param("workspace", workspace).query(String.class).optional().orElseThrow(Projects::notFound);
		activity.add(workspace, userId, Action.PROJECT_DELETED, name, null);
	}

	private static void found(int rows) {
		if (rows == 0) {
			throw notFound();
		}
	}

	private static ApiProblemException notFound() {
		return new ApiProblemException(HttpStatus.NOT_FOUND, "Not found", "There is no such project in this workspace.");
	}

}
