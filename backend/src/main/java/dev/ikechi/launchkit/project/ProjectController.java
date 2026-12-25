package dev.ikechi.launchkit.project;

import java.util.List;
import java.util.UUID;

import dev.ikechi.launchkit.project.Projects.Project;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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
@RequestMapping("/api/v1/workspaces/{workspace}/projects")
@Tag(name = "Projects")
class ProjectController {

	private final Projects projects;

	ProjectController(Projects projects) {
		this.projects = projects;
	}

	record ProjectRequest(@NotBlank @Size(max = 120) String name) {
	}

	@GetMapping
	List<Project> list(Authentication user, @PathVariable UUID workspace) {
		return projects.list(id(user), workspace);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	Project create(Authentication user, @PathVariable UUID workspace, @Valid @RequestBody ProjectRequest request) {
		return projects.create(id(user), workspace, request.name());
	}

	@PatchMapping("/{project}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void rename(Authentication user, @PathVariable UUID workspace, @PathVariable UUID project,
			@Valid @RequestBody ProjectRequest request) {
		projects.rename(id(user), workspace, project, request.name());
	}

	@DeleteMapping("/{project}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(Authentication user, @PathVariable UUID workspace, @PathVariable UUID project) {
		projects.delete(id(user), workspace, project);
	}

	private static long id(Authentication user) {
		return Long.parseLong(user.getName());
	}

}
