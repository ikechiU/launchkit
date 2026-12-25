package dev.ikechi.launchkit.account;

import dev.ikechi.launchkit.auth.RefreshCookie;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Auth")
class AccountController {

	private final Accounts accounts;

	private final RefreshCookie cookie;

	AccountController(Accounts accounts, RefreshCookie cookie) {
		this.accounts = accounts;
		this.cookie = cookie;
	}

	record DeleteRequest(@NotBlank String password) {
	}

	@PostMapping("/api/v1/me/delete")
	@Operation(summary = "Delete your account, and every workspace only you are in")
	ResponseEntity<Void> delete(Authentication user, @Valid @RequestBody DeleteRequest request) {
		accounts.delete(Long.parseLong(user.getName()), request.password());
		return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie.clear().toString()).build();
	}

}
