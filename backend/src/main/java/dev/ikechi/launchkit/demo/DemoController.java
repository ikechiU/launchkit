package dev.ikechi.launchkit.demo;

import dev.ikechi.launchkit.auth.AuthController;
import dev.ikechi.launchkit.auth.AuthDtos.AuthResponse;
import dev.ikechi.launchkit.auth.AuthService;
import dev.ikechi.launchkit.auth.RefreshCookie;
import dev.ikechi.launchkit.demo.Demos.Demo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Demo")
class DemoController {

	private final Demos demos;

	private final AuthService auth;

	private final AuthController sessions;

	DemoController(Demos demos, AuthService auth, AuthController sessions) {
		this.demos = demos;
		this.auth = auth;
		this.sessions = sessions;
	}

	@PostMapping("/api/v1/auth/demo")
	@Operation(summary = "Make a private demo and be signed in as its owner", description = "It is deleted after 48 hours.")
	ResponseEntity<AuthResponse> start() {
		return sessions.respond(HttpStatus.CREATED, demos.start());
	}

	@PostMapping("/api/v1/auth/demo/people/{person}")
	@Operation(summary = "Become someone else in the same demo", description = "The refresh cookie says which demo that is.")
	ResponseEntity<AuthResponse> become(@PathVariable long person,
			@CookieValue(name = RefreshCookie.NAME, defaultValue = "") String token) {
		return sessions.respond(HttpStatus.OK, auth.switchInDemo(token, person));
	}

	@PostMapping("/api/v1/auth/demo/join")
	@Operation(summary = "Accept an invite inside a demo, as the person it was written to")
	ResponseEntity<AuthResponse> join(@Valid @RequestBody JoinRequest request,
			@CookieValue(name = RefreshCookie.NAME, defaultValue = "") String token) {
		var session = demos.join(request.token());
		auth.logout(token);
		return sessions.respond(HttpStatus.OK, session);
	}

	record JoinRequest(@NotBlank @Size(max = 100) String token) {
	}

	@GetMapping("/api/v1/demo")
	@Operation(summary = "The people in your demo, and when it is deleted")
	Demo mine(Authentication user) {
		return demos.of(Long.parseLong(user.getName()));
	}

}
