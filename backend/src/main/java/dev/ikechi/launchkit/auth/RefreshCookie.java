package dev.ikechi.launchkit.auth;

import java.time.Duration;

import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/** The refresh-token cookie: HttpOnly, Secure, SameSite=Strict, scoped to /api/v1/auth. */
@Component
public class RefreshCookie {

	public static final String NAME = "lk_refresh";

	public static final String PATH = "/api/v1/auth";

	private final AuthProperties properties;

	public RefreshCookie(AuthProperties properties) {
		this.properties = properties;
	}

	public ResponseCookie issue(String token) {
		return build(token, properties.refreshTokenTtl());
	}

	public ResponseCookie clear() {
		return build("", Duration.ZERO);
	}

	private ResponseCookie build(String value, Duration maxAge) {
		return ResponseCookie.from(NAME, value)
			.httpOnly(true)
			.secure(properties.cookieSecure())
			.sameSite("Strict")
			.path(PATH)
			.maxAge(maxAge)
			.build();
	}

}
