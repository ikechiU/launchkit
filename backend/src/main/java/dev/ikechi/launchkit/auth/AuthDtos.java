package dev.ikechi.launchkit.auth;

import dev.ikechi.launchkit.user.User;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Request and response bodies for /api/v1/auth and /api/v1/me. */
public final class AuthDtos {

	private AuthDtos() {
	}

	public record RegisterRequest(
			@Schema(example = "jamie@example.org") @NotBlank @Email @Size(max = 254) String email,
			@Schema(description = "Honeypot: hidden in the form and must stay empty") String website,
			@Schema(description = "Milliseconds the visitor spent on the form; under 2000 is rejected as a bot",
					example = "8000") Long formElapsedMs) {
	}

	/** @param token from the link in the email, or from an invite */
	public record NewAccountRequest(@NotBlank @Size(max = 100) String token,
			@Schema(example = "Jamie Rivera") @NotBlank @Size(max = 120) String fullName,
			@Schema(description = "At least 10 characters") @NotBlank @Size(min = 10, max = 72) String password) {
	}

	public record ForgotRequest(@NotBlank @Email @Size(max = 254) String email) {
	}

	public record ResetRequest(@NotBlank @Size(max = 100) String token,
			@Schema(description = "At least 10 characters") @NotBlank @Size(min = 10, max = 72) String password) {
	}

	public record LoginRequest(@NotBlank @Email String email, @NotBlank String password) {
	}

	/** The refresh token is not in the body: it is an HttpOnly cookie scoped to /api/v1/auth. */
	public record AuthResponse(String accessToken, String tokenType, long expiresIn, MeResponse user) {
	}

	/** @param demo a made-up person in a visitor's demo */
	public record MeResponse(long id, String email, String fullName, boolean demo) {

		public static MeResponse of(User user) {
			return new MeResponse(user.id(), user.email(), user.fullName(), user.demoId() != null);
		}

	}

}
