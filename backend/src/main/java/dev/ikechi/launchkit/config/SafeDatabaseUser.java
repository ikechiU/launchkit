package dev.ikechi.launchkit.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Stops the application from starting as a database user that Postgres exempts from row-level security.
 * Everything would seem to work, but workspaces would be kept apart by the application's code alone.
 */
@Component
class SafeDatabaseUser implements InitializingBean {

	private final JdbcClient db;

	SafeDatabaseUser(JdbcClient db) {
		this.db = db;
	}

	@Override
	public void afterPropertiesSet() {
		boolean exempt = db.sql("SELECT rolsuper OR rolbypassrls FROM pg_roles WHERE rolname = current_user")
			.query(Boolean.class).single();
		if (exempt) {
			throw new IllegalStateException("The database user is a superuser or bypasses row-level security, so "
					+ "workspaces would not be kept apart. Use an ordinary user: see the README.");
		}
	}

}
