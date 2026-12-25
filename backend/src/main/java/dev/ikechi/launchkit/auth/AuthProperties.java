package dev.ikechi.launchkit.auth;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param jwtSecret       HMAC key for access tokens, at least 32 characters. Required in production
 *                        ({@code APP_AUTH_JWT_SECRET}); elsewhere a random key is generated at startup.
 * @param accessTokenTtl  lifetime of an access token (held in memory by the browser)
 * @param refreshTokenTtl lifetime of a refresh token (HttpOnly cookie)
 * @param cookieSecure    Secure flag on the refresh cookie; true everywhere except plain-HTTP local runs
 * @param issuer          {@code iss} claim written and required on every access token
 */
@ConfigurationProperties("app.auth")
public record AuthProperties(
		String jwtSecret,
		@DefaultValue("15m") Duration accessTokenTtl,
		@DefaultValue("7d") Duration refreshTokenTtl,
		@DefaultValue("true") boolean cookieSecure,
		@DefaultValue("launchkit") String issuer) {
}
