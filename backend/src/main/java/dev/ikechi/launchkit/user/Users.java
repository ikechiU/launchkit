package dev.ikechi.launchkit.user;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** People. They belong to no single workspace, so this table has no row-level security. */
@Repository
public class Users {

	private static final String SELECT = "SELECT id, email, password_hash, full_name, demo_id FROM users ";

	private final JdbcClient db;

	Users(JdbcClient db) {
		this.db = db;
	}

	/** @throws org.springframework.dao.DuplicateKeyException if the email is taken */
	public User add(String email, String passwordHash, String fullName) {
		return db.sql("""
				INSERT INTO users (email, password_hash, full_name) VALUES (:email, :hash, :name)
				RETURNING id, email, password_hash, full_name, demo_id""")
			.param("email", User.normalizeEmail(email)).param("hash", passwordHash).param("name", fullName)
			.query(User.class).single();
	}

	public User addToDemo(UUID demo, String role, String email, String fullName) {
		return db.sql("""
				INSERT INTO users (email, full_name, demo_id, demo_role) VALUES (:email, :name, :demo, :role)
				RETURNING id, email, password_hash, full_name, demo_id""")
			.param("email", email).param("name", fullName).param("demo", demo).param("role", role).query(User.class).single();
	}

	public Optional<User> byId(long id) {
		return db.sql(SELECT + "WHERE id = :id").param("id", id).query(User.class).optional();
	}

	/** A real account. People in demos can't be found this way, so nobody can sign in as one. */
	public Optional<User> byEmail(String email) {
		return db.sql(SELECT + "WHERE email = :email AND demo_id IS NULL").param("email", User.normalizeEmail(email)).query(User.class)
			.optional();
	}

	public Optional<User> inDemo(UUID demo, String email) {
		return db.sql(SELECT + "WHERE demo_id = :demo AND email = :email").param("demo", demo).param("email", email)
			.query(User.class).optional();
	}

	public void setPassword(long id, String hash) {
		db.sql("UPDATE users SET password_hash = :hash WHERE id = :id").param("hash", hash).param("id", id).update();
	}

	/** They are using the account, so it isn't deleted. */
	public void seen(long id, OffsetDateTime at) {
		db.sql("UPDATE users SET last_seen_at = :at, warned_at = NULL WHERE id = :id").param("at", at).param("id", id).update();
	}

	public boolean exists(long id) {
		return byId(id).isPresent();
	}

}
