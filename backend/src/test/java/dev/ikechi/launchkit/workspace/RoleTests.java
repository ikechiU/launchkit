package dev.ikechi.launchkit.workspace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import dev.ikechi.launchkit.ApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

class RoleTests extends ApiTest {

	@Autowired
	JdbcClient db;

	@Autowired
	TransactionTemplate transaction;

	@Autowired
	WorkspaceAccess access;

	Person owner;

	Person admin;

	Person member;

	String workspace;

	@BeforeEach
	void aTeam() throws Exception {
		owner = person("Olu");
		admin = person("Ada");
		member = person("Max");
		workspace = workspace(owner, "Team");
		join(admin, Role.ADMIN);
		join(member, Role.MEMBER);
	}

	@Test
	void membersWorkOnProjectsButManageNothing() throws Exception {
		String project = project(member, workspace, "Launch");
		call(member, patch("/api/v1/workspaces/{w}/projects/{p}", workspace, project), "{\"name\": \"Relaunch\"}")
			.andExpect(status().isNoContent());
		call(member, get("/api/v1/workspaces/{w}/projects", workspace)).andExpect(jsonPath("$[0].name").value("Relaunch"))
			.andExpect(jsonPath("$[0].createdBy").value("Max"));
		call(member, get("/api/v1/workspaces/{w}/members", workspace)).andExpect(jsonPath("$.length()").value(3));

		call(member, patch("/api/v1/workspaces/{w}", workspace), "{\"name\": \"Mine\"}").andExpect(status().isForbidden());
		change(member, member, "OWNER").andExpect(status().isForbidden());
		remove(member, admin).andExpect(status().isForbidden());
	}

	@Test
	void adminsManageEveryoneButOwners() throws Exception {
		call(admin, patch("/api/v1/workspaces/{w}", workspace), "{\"name\": \" New name \"}")
			.andExpect(jsonPath("$.name").value("New name"));
		change(admin, member, "ADMIN").andExpect(status().isNoContent());

		change(admin, admin, "OWNER").andExpect(status().isForbidden());
		change(admin, owner, "MEMBER").andExpect(status().isForbidden());
		remove(admin, owner).andExpect(status().isForbidden());
		call(admin, delete("/api/v1/workspaces/{w}", workspace)).andExpect(status().isForbidden());
		remove(admin, member).andExpect(status().isNoContent());
	}

	@Test
	void aRemovedPersonIsOutAtOnceWithTheSameToken() throws Exception {
		call(member, get("/api/v1/workspaces/{w}/projects", workspace)).andExpect(status().isOk());
		remove(admin, member).andExpect(status().isNoContent());
		call(member, get("/api/v1/workspaces/{w}/projects", workspace)).andExpect(status().isNotFound());
		call(member, get("/api/v1/workspaces")).andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void theLastOwnerCannotLeaveOrStepDown() throws Exception {
		remove(owner, owner).andExpect(status().isConflict());
		change(owner, owner, "MEMBER").andExpect(status().isConflict());

		change(owner, admin, "OWNER").andExpect(status().isNoContent());
		remove(owner, owner).andExpect(status().isNoContent());
		remove(admin, admin).andExpect(status().isConflict());
	}

	@Test
	void twoOwnersLeavingAtOnceStillLeaveOne() throws Exception {
		for (int round = 0; round < 10; round++) {
			Person first = person("First");
			Person second = person("Second");
			workspace = workspace(first, "Race");
			join(second, Role.OWNER);
			try (ExecutorService both = Executors.newFixedThreadPool(2)) {
				List<Future<Integer>> answers = both.invokeAll(List.of(leave(first), leave(second)));
				List<Integer> codes = List.of(answers.get(0).get(), answers.get(1).get()).stream().sorted().toList();
				assertEquals(List.of(204, 409), codes);
			}
		}
	}

	@Test
	void deletingAWorkspaceTakesItsContents() throws Exception {
		project(owner, workspace, "Gone soon");
		call(owner, delete("/api/v1/workspaces/{w}", workspace)).andExpect(status().isNoContent());
		call(member, get("/api/v1/workspaces")).andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void refusesNamesAndRolesThatMakeNoSense() throws Exception {
		call(owner, post("/api/v1/workspaces"), "{\"name\": \"  \"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.name").exists());
		change(owner, member, "KING").andExpect(status().isBadRequest());
		call(owner, delete("/api/v1/workspaces/{w}/members/{m}", workspace, person("Stranger").id()))
			.andExpect(status().isNotFound());
	}

	private Callable<Integer> leave(Person person) {
		return () -> remove(person, person).andReturn().getResponse().getStatus();
	}

	private ResultActions change(Person by, Person whom, String role) throws Exception {
		return call(by, patch("/api/v1/workspaces/{w}/members/{m}", workspace, whom.id()),
				"{\"role\": \"%s\"}".formatted(role));
	}

	private ResultActions remove(Person by, Person whom) throws Exception {
		return call(by, delete("/api/v1/workspaces/{w}/members/{m}", workspace, whom.id()));
	}

	/** Until invites exist. */
	private void join(Person person, Role role) {
		transaction.executeWithoutResult(tx -> {
			access.open(UUID.fromString(workspace));
			db.sql("INSERT INTO memberships (workspace_id, user_id, role) VALUES (:w, :u, :role)")
				.param("w", UUID.fromString(workspace)).param("u", person.id()).param("role", role.name()).update();
		});
	}

}
