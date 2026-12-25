package dev.ikechi.launchkit.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Links that prove someone reads an address. Each works once, and a new one replaces the last. */
@Repository
class EmailLinks {

	enum Kind {

		SIGN_UP(Duration.ofHours(24)), RESET(Duration.ofHours(1));

		final Duration lifetime;

		Kind(Duration lifetime) {
			this.lifetime = lifetime;
		}

	}

	private final JdbcClient db;

	private final Clock clock;

	EmailLinks(JdbcClient db, Clock clock) {
		this.db = db;
		this.clock = clock;
	}

	void keep(Kind kind, String email, String token) {
		db.sql("""
				INSERT INTO email_links (kind, email, token_hash, expires_at) VALUES (:kind, :email, :hash, :expires)
				ON CONFLICT (kind, email) DO UPDATE SET token_hash = EXCLUDED.token_hash, expires_at = EXCLUDED.expires_at""")
			.param("kind", kind.name()).param("email", email).param("hash", Secrets.hash(token))
			.param("expires", now().plus(kind.lifetime)).update();
	}

	/** The address a link was sent to, if the link still works. */
	Optional<String> read(Kind kind, String token) {
		return db.sql("SELECT email FROM email_links WHERE kind = :kind AND token_hash = :hash AND expires_at > :now")
			.param("kind", kind.name()).param("hash", Secrets.hash(token)).param("now", now()).query(String.class).optional();
	}

	/** The same, and uses it up. Of two requests at once, only one gets the address. */
	Optional<String> use(Kind kind, String token) {
		return db.sql("DELETE FROM email_links WHERE kind = :kind AND token_hash = :hash AND expires_at > :now RETURNING email")
			.param("kind", kind.name()).param("hash", Secrets.hash(token)).param("now", now()).query(String.class).optional();
	}

	private OffsetDateTime now() {
		return clock.instant().atOffset(ZoneOffset.UTC);
	}

}
