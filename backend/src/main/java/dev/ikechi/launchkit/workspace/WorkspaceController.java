package dev.ikechi.launchkit.workspace;

import java.util.List;
import java.util.UUID;

import dev.ikechi.launchkit.workspace.Workspaces.Member;
import dev.ikechi.launchkit.workspace.Workspaces.Workspace;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/workspaces")
@Tag(name = "Workspaces")
class WorkspaceController {

	private final Workspaces workspaces;

	WorkspaceController(Workspaces workspaces) {
		this.workspaces = workspaces;
	}

	record NameRequest(@NotBlank @Size(max = 80) String name) {
	}

	record RoleRequest(@NotNull Role role) {
	}

	@GetMapping
	@Operation(summary = "The workspaces you belong to, with your role in each")
	List<Workspace> mine(Authentication user) {
		return workspaces.of(id(user));
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@Operation(summary = "Create a workspace and become its owner")
	Workspace create(Authentication user, @Valid @RequestBody NameRequest request) {
		return workspaces.create(id(user), request.name());
	}

	@PatchMapping("/{workspace}")
	@Operation(summary = "Rename it (admins and owners)")
	Workspace rename(Authentication user, @PathVariable UUID workspace, @Valid @RequestBody NameRequest request) {
		return workspaces.rename(id(user), workspace, request.name());
	}

	@DeleteMapping("/{workspace}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Delete it and everything in it (owners)")
	void delete(Authentication user, @PathVariable UUID workspace) {
		workspaces.delete(id(user), workspace);
	}

	@GetMapping("/{workspace}/members")
	@Operation(summary = "Everyone in the workspace")
	List<Member> members(Authentication user, @PathVariable UUID workspace) {
		return workspaces.members(id(user), workspace);
	}

	@PatchMapping("/{workspace}/members/{member}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Change someone's role (admins and owners; only owners for owners)")
	void changeRole(Authentication user, @PathVariable UUID workspace, @PathVariable long member,
			@Valid @RequestBody RoleRequest request) {
		workspaces.changeRole(id(user), workspace, member, request.role());
	}

	@DeleteMapping("/{workspace}/members/{member}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Remove someone (admins and owners), or leave")
	void remove(Authentication user, @PathVariable UUID workspace, @PathVariable long member) {
		workspaces.remove(id(user), workspace, member);
	}

	private static long id(Authentication user) {
		return Long.parseLong(user.getName());
	}

}
