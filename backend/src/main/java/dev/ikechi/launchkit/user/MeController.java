package dev.ikechi.launchkit.user;

import dev.ikechi.launchkit.auth.AuthDtos.MeResponse;
import dev.ikechi.launchkit.auth.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Auth")
class MeController {

	private final AuthService auth;

	MeController(AuthService auth) {
		this.auth = auth;
	}

	@GetMapping("/api/v1/me")
	@Operation(summary = "The signed-in user")
	MeResponse me(Authentication user) {
		return MeResponse.of(auth.signedIn(Long.parseLong(user.getName())));
	}

}
