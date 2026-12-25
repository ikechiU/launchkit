package dev.ikechi.launchkit.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import dev.ikechi.launchkit.ApiTest;
import dev.ikechi.launchkit.workspace.WorkspaceAccess;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

class PlanTests extends ApiTest {

	@Autowired
	JdbcClient db;

	@Autowired
	TransactionTemplate transaction;

	@Autowired
	WorkspaceAccess access;

	Person owner;

	String workspace;

	@BeforeEach
	void aFreeWorkspace() throws Exception {
		owner = person("Olu");
		workspace = workspace(owner, "Team");
		// Free has five places; two are left
		for (String name : List.of("Ada", "Max")) {
			sql("INSERT INTO memberships (workspace_id, user_id, role) VALUES ('%s', %d, 'MEMBER')".formatted(workspace, person(name).id()));
		}
	}

	@Test
	void startsFreeAndShowsWhatIsUsed() throws Exception {
		project(owner, workspace, "One");
		invite("a@example.org").andExpect(status().isNoContent());
		plan().andExpect(jsonPath("$.plan").value("FREE")).andExpect(jsonPath("$.members").value(3))
			.andExpect(jsonPath("$.invites").value(1)).andExpect(jsonPath("$.projects").value(1))
			.andExpect(jsonPath("$.offers.length()").value(3)).andExpect(jsonPath("$.offers[1].dollarsAMonth").value(19))
			.andExpect(jsonPath("$.offers[2].projects").isEmpty());
	}

	@Test
	void theProjectLimitHoldsWhenManyArriveAtOnce() throws Exception {
		List<Integer> answers = together(Collections.nCopies(12, () -> addProject().andReturn().getResponse().getStatus()));
		assertEquals(3, Collections.frequency(answers, 201));
		assertEquals(9, Collections.frequency(answers, 409));

		change("PRO");
		addProject().andExpect(status().isCreated());
	}

	@Test
	void theLastSeatIsTakenOnce() throws Exception {
		List<Integer> answers = together(Collections.nCopies(8,
				() -> invite(UUID.randomUUID() + "@example.org").andReturn().getResponse().getStatus()));
		assertEquals(2, Collections.frequency(answers, 204));
		assertEquals(6, Collections.frequency(answers, 409));
	}

	@Test
	void cancelledAndExpiredInvitesFreeTheirSeats() throws Exception {
		invite("a@example.org");
		invite("b@example.org");
		invite("c@example.org").andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Plan limit reached"));

		String id = read(invites(), "$[0].id");
		call(owner, post("/api/v1/workspaces/{w}/invites/{i}/resend", workspace, id)).andExpect(status().isNoContent());
		call(owner, delete("/api/v1/workspaces/{w}/invites/{i}", workspace, id)).andExpect(status().isNoContent());
		invite("c@example.org").andExpect(status().isNoContent());

		sql("UPDATE invites SET expires_at = now() - interval '1 second' WHERE email = 'a@example.org' OR email = 'b@example.org'");
		invite("d@example.org").andExpect(status().isNoContent());
		// Sending the expired one again would need a seat that is now taken
		String expired = read(invites(), "$[2].id");
		call(owner, post("/api/v1/workspaces/{w}/invites/{i}/resend", workspace, expired)).andExpect(status().isConflict());
	}

	@Test
	void aSmallerPlanKeepsEverythingButAddsNothing() throws Exception {
		change("PRO");
		List<String> projects = new ArrayList<>();
		for (int i = 0; i < 5; i++) {
			projects.add(project(owner, workspace, "Project " + i));
		}
		change("FREE");

		call(owner, get("/api/v1/workspaces/{w}/projects", workspace)).andExpect(jsonPath("$.length()").value(5));
		call(owner, patch("/api/v1/workspaces/{w}/projects/{p}", workspace, projects.get(0)), "{\"name\": \"Still editable\"}")
			.andExpect(status().isNoContent());
		addProject().andExpect(status().isConflict());
		for (int i = 0; i < 2; i++) {
			call(owner, delete("/api/v1/workspaces/{w}/projects/{p}", workspace, projects.get(i)));
		}
		addProject().andExpect(status().isConflict()); // three left, which is the limit
		call(owner, delete("/api/v1/workspaces/{w}/projects/{p}", workspace, projects.get(2)));
		addProject().andExpect(status().isCreated());
	}

	@Test
	void anInviteFromABiggerPlanCannotOverfillASmallerOne() throws Exception {
		change("PRO");
		List<Person> guests = List.of(person("A"), person("B"), person("C"));
		List<String> tokens = new ArrayList<>();
		for (Person guest : guests) {
			invite(read(call(guest, get("/api/v1/me")), "$.email")).andExpect(status().isNoContent());
			tokens.add(post.newestToken());
		}
		change("FREE");
		List<Callable<Integer>> joining = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			int guest = i;
			joining.add(() -> accept(guests.get(guest), tokens.get(guest)).andReturn().getResponse().getStatus());
		}
		assertEquals(List.of(200, 200, 409), together(joining));

		// The one left over keeps the invite, and it works once there is room
		change("PRO");
		assertEquals(List.of(200, 404, 404), together(joining));
	}

	private ResultActions plan() throws Exception {
		return call(owner, get("/api/v1/workspaces/{w}/plan", workspace));
	}

	/** As if it had been paid for; BillingTests covers paying. */
	private void change(String plan) {
		sql("UPDATE workspaces SET plan = '" + plan + "'");
	}

	private ResultActions addProject() throws Exception {
		return call(owner, post("/api/v1/workspaces/{w}/projects", workspace), "{\"name\": \"Another\"}");
	}

	private ResultActions invite(String email) throws Exception {
		return call(owner, post("/api/v1/workspaces/{w}/invites", workspace),
				"{\"email\": \"%s\", \"role\": \"MEMBER\"}".formatted(email));
	}

	private ResultActions invites() throws Exception {
		return call(owner, get("/api/v1/workspaces/{w}/invites", workspace));
	}

	private ResultActions accept(Person person, String token) throws Exception {
		return call(person, post("/api/v1/invites/accept"), "{\"token\": \"%s\"}".formatted(token));
	}

	private void sql(String sql) {
		transaction.executeWithoutResult(tx -> {
			access.open(UUID.fromString(workspace));
			db.sql(sql).update();
		});
	}

	private static List<Integer> together(List<Callable<Integer>> attempts) throws Exception {
		try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
			List<Integer> answers = new ArrayList<>();
			for (Future<Integer> answer : pool.invokeAll(attempts)) {
				answers.add(answer.get());
			}
			return answers.stream().sorted().toList();
		}
	}

}
