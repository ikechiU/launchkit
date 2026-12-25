package dev.ikechi.launchkit.invite;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import dev.ikechi.launchkit.workspace.Role;
import dev.ikechi.launchkit.workspace.WorkspaceAccess;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** For demos: keeps each email where the workspace's admins can read it. Nothing is sent to anyone. */
@Service
public class Emails {

	private final JdbcClient db;

	private final WorkspaceAccess access;

	Emails(JdbcClient db, WorkspaceAccess access) {
		this.db = db;
		this.access = access;
	}

	public record Email(long id, String recipient, String subject, String body, String link, OffsetDateTime at) {
	}

	void keep(UUID workspace, String recipient, String subject, String body, String link) {
		db.sql("""
				INSERT INTO emails (workspace_id, recipient, subject, body, link)
				VALUES (:workspace, :recipient, :subject, :body, :link)""")
			.param("workspace", workspace).param("recipient", recipient).param("subject", subject).param("body", body)
			.param("link", link).update();
	}

	@Transactional(readOnly = true)
	public List<Email> list(long userId, UUID workspace) {
		access.enter(userId, workspace, Role.ADMIN);
		return db.sql("""
				SELECT id, recipient, subject, body, link, at FROM emails WHERE workspace_id = :workspace
				ORDER BY id DESC LIMIT 50""").param("workspace", workspace).query(Email.class).list();
	}

}
