package dev.ikechi.launchkit.invite;

import java.util.List;
import java.util.UUID;

import dev.ikechi.launchkit.auth.AuthController;
import dev.ikechi.launchkit.auth.AuthDtos.AuthResponse;
import dev.ikechi.launchkit.auth.AuthDtos.NewAccountRequest;
import dev.ikechi.launchkit.invite.Emails.Email;
import dev.ikechi.launchkit.invite.Invites.Invite;
import dev.ikechi.launchkit.invite.Invites.Preview;
import dev.ikechi.launchkit.workspace.Role;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Invites")
class InviteController {

	private final Invites invites;

	private final Emails emails;

	private final AuthController sessions;

	InviteController(Invites invites, Emails emails, AuthController sessions) {
		this.invites = invites;
		this.emails = emails;
		this.sessions = sessions;
	}

	record InviteRequest(@NotBlank @jakarta.validation.constraints.Email @Size(max = 254) String email, @NotNull Role role) {
	}

	record TokenRequest(@NotBlank @Size(max = 100) String token) {
	}

	record Joined(UUID workspace) {
	}

	@GetMapping("/workspaces/{workspace}/invites")
	@Operation(summary = "Invites nobody has accepted yet (admins and owners)")
	List<Invite> pending(Authentication user, @PathVariable UUID workspace) {
		return invites.pending(id(user), workspace);
	}

	@PostMapping("/workspaces/{workspace}/invites")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Invite someone as a member or admin (admins and owners)")
	void send(Authentication user, @PathVariable UUID workspace, @Valid @RequestBody InviteRequest request) {
		invites.send(id(user), workspace, request.email(), request.role());
	}

	@PostMapping("/workspaces/{workspace}/invites/{invite}/resend")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Send a new link; the old one stops working")
	void sendAgain(Authentication user, @PathVariable UUID workspace, @PathVariable UUID invite) {
		invites.sendAgain(id(user), workspace, invite);
	}

	@DeleteMapping("/workspaces/{workspace}/invites/{invite}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void cancel(Authentication user, @PathVariable UUID workspace, @PathVariable UUID invite) {
		invites.cancel(id(user), workspace, invite);
	}

	@GetMapping("/workspaces/{workspace}/emails")
	@Operation(summary = "A demo's latest emails, which are kept here and not sent (admins and owners)")
	List<Email> emails(Authentication user, @PathVariable UUID workspace) {
		return emails.list(id(user), workspace);
	}

	@PostMapping("/invites/preview")
	@Operation(summary = "What an invite's link is for. No sign-in needed")
	Preview preview(@Valid @RequestBody TokenRequest request) {
		return invites.preview(request.token());
	}

	@PostMapping("/auth/invited")
	@Operation(summary = "Sign up with the address that was invited; the invite is still to be accepted")
	ResponseEntity<AuthResponse> signUp(@Valid @RequestBody NewAccountRequest request) {
		return sessions.respond(HttpStatus.CREATED, invites.signUp(request.token(), request.fullName(), request.password()));
	}

	@PostMapping("/invites/accept")
	@Operation(summary = "Join, signed in with the address that was invited")
	Joined accept(Authentication user, @Valid @RequestBody TokenRequest request) {
		return new Joined(invites.accept(id(user), request.token()));
	}

	private static long id(Authentication user) {
		return Long.parseLong(user.getName());
	}

}
