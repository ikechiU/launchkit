package dev.ikechi.launchkit.auth;

import dev.ikechi.launchkit.auth.AuthDtos.AuthResponse;
import dev.ikechi.launchkit.auth.AuthDtos.ForgotRequest;
import dev.ikechi.launchkit.auth.AuthDtos.NewAccountRequest;
import dev.ikechi.launchkit.auth.AuthDtos.ResetRequest;
import dev.ikechi.launchkit.auth.AuthDtos.LoginRequest;
import dev.ikechi.launchkit.auth.AuthDtos.MeResponse;
import dev.ikechi.launchkit.auth.AuthDtos.RegisterRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Auth")
public class AuthController {

	private final AuthService auth;

	private final RefreshCookie cookie;

	public AuthController(AuthService auth, RefreshCookie cookie) {
		this.auth = auth;
		this.cookie = cookie;
	}

	@PostMapping("/register")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Ask for a link to sign up with", description = "The answer doesn't say whether the address has an account.")
	public void register(@Valid @RequestBody RegisterRequest request) {
		auth.register(request);
	}

	@PostMapping("/confirm")
	@Operation(summary = "Finish signing up with the token from the emailed link, and be signed in")
	public ResponseEntity<AuthResponse> confirm(@Valid @RequestBody NewAccountRequest request) {
		return respond(HttpStatus.CREATED, auth.confirm(request.token(), request.fullName(), request.password()));
	}

	@PostMapping("/forgot")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Ask for a link to choose a new password", description = "The answer doesn't say whether the address has an account.")
	public void forgot(@Valid @RequestBody ForgotRequest request) {
		auth.forgot(request.email());
	}

	@PostMapping("/reset")
	@Operation(summary = "Choose a new password with the token from the emailed link; every other session ends")
	public ResponseEntity<AuthResponse> reset(@Valid @RequestBody ResetRequest request) {
		return respond(HttpStatus.OK, auth.reset(request.token(), request.password()));
	}

	@PostMapping("/login")
	@Operation(summary = "Sign in with email and password (10 per minute per IP)")
	public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
		return respond(HttpStatus.OK, auth.login(request.email(), request.password()));
	}

	@PostMapping("/refresh")
	@Operation(summary = "Exchange the refresh cookie for a new access token; the cookie is rotated")
	public ResponseEntity<?> refresh(@CookieValue(name = RefreshCookie.NAME, required = false) String token) {
		if (token == null || token.isBlank()) {
			return unauthorized("No refresh token.");
		}
		try {
			return respond(HttpStatus.OK, auth.refresh(token));
		}
		catch (RefreshTokens.InvalidRefreshTokenException ex) {
			return unauthorized("Session expired. Please sign in again.");
		}
	}

	@PostMapping("/logout")
	@Operation(summary = "Revoke the refresh-token family and clear the cookie")
	public ResponseEntity<Void> logout(@CookieValue(name = RefreshCookie.NAME, required = false) String token) {
		if (token != null && !token.isBlank()) {
			auth.logout(token);
		}
		return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie.clear().toString()).build();
	}

	public ResponseEntity<AuthResponse> respond(HttpStatus status, AuthService.Session session) {
		AuthResponse body = new AuthResponse(session.accessToken().value(), "Bearer",
				session.accessToken().lifetimeSeconds(),
				MeResponse.of(session.user()));
		return ResponseEntity.status(status)
			.header(HttpHeaders.SET_COOKIE, cookie.issue(session.refreshToken()).toString())
			.header(HttpHeaders.CACHE_CONTROL, "no-store")
			.body(body);
	}

	private ResponseEntity<ProblemDetail> unauthorized(String detail) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, detail);
		problem.setTitle("Not signed in");
		return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
			.header(HttpHeaders.SET_COOKIE, cookie.clear().toString())
			.body(problem);
	}

}
