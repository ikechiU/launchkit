package dev.ikechi.launchkit.auth;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Opaque refresh tokens with rotation and reuse detection.
 *
 * <p>Each sign-in starts a family. A refresh revokes the presented token and issues the next one in the
 * same family. If a token that was already used is presented again, someone replayed it, so the whole
 * family is revoked and every device holding it must sign in again.
 */
@Service
public class RefreshTokens {

	private static final Logger log = LoggerFactory.getLogger(RefreshTokens.class);

	private final JdbcClient db;

	private final AuthProperties properties;

	private final Clock clock;

	RefreshTokens(JdbcClient db, AuthProperties properties, Clock clock) {
		this.db = db;
		this.properties = properties;
		this.clock = clock;
	}

	private record Row(long userId, UUID familyId, OffsetDateTime expiresAt, OffsetDateTime revokedAt) {
	}

	/** Returns the raw token for the cookie. Only its hash is stored. */
	@Transactional
	public String startFamily(long userId) {
		return issue(userId, UUID.randomUUID());
	}

	// The revocation on reuse must be committed even though the call fails.
	@Transactional(noRollbackFor = InvalidRefreshTokenException.class)
	public Rotation rotate(String rawToken) {
		Row current = lock(rawToken).orElseThrow(() -> new InvalidRefreshTokenException("unknown refresh token"));
		if (current.revokedAt() != null) {
			int revoked = revoke(current.familyId());
			log.warn("Refresh token reuse for user {}: revoked {} token(s)", current.userId(), revoked);
			throw new InvalidRefreshTokenException("refresh token was already used");
		}
		if (!clock.instant().isBefore(current.expiresAt().toInstant())) {
			throw new InvalidRefreshTokenException("refresh token expired");
		}
		revoke(current.familyId());
		return new Rotation(current.userId(), issue(current.userId(), current.familyId()));
	}

	/** Signs out. Unknown tokens are ignored. */
	@Transactional
	public void revokeFamilyOf(String rawToken) {
		lock(rawToken).ifPresent(row -> revoke(row.familyId()));
	}

	/** Signs the person out everywhere. */
	@Transactional
	public void revokeAll(long userId) {
		db.sql("UPDATE refresh_tokens SET revoked_at = :now WHERE user_id = :user AND revoked_at IS NULL")
			.param("now", at(clock.instant())).param("user", userId).update();
	}

	/** Locks the row, so two refreshes at once with the same token cannot both succeed. */
	private Optional<Row> lock(String rawToken) {
		return db.sql("""
				SELECT user_id, family_id, expires_at, revoked_at FROM refresh_tokens
				WHERE token_hash = :hash FOR UPDATE""").param("hash", Secrets.hash(rawToken)).query(Row.class).optional();
	}

	private int revoke(UUID family) {
		return db.sql("UPDATE refresh_tokens SET revoked_at = :now WHERE family_id = :family AND revoked_at IS NULL")
			.param("now", at(clock.instant())).param("family", family).update();
	}

	private String issue(long userId, UUID family) {
		String raw = Secrets.create();
		db.sql("""
				INSERT INTO refresh_tokens (token_hash, user_id, family_id, expires_at)
				VALUES (:hash, :user, :family, :expires)""")
			.param("hash", Secrets.hash(raw)).param("user", userId).param("family", family)
			.param("expires", at(clock.instant().plus(properties.refreshTokenTtl()))).update();
		return raw;
	}

	private static OffsetDateTime at(Instant instant) {
		return instant.atOffset(ZoneOffset.UTC);
	}

	public record Rotation(long userId, String refreshToken) {
	}

	public static class InvalidRefreshTokenException extends RuntimeException {

		InvalidRefreshTokenException(String message) {
			super(message);
		}

	}

}
