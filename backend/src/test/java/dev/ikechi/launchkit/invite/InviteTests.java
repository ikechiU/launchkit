package dev.ikechi.launchkit.invite;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import dev.ikechi.launchkit.ApiTest;
import dev.ikechi.launchkit.auth.Secrets;
import dev.ikechi.launchkit.workspace.WorkspaceAccess;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

class InviteTests extends ApiTest {

	@Autowired
	JdbcClient db;

	@Autowired
	TransactionTemplate transaction;

	@Autowired
	WorkspaceAccess access;

	Person owner;

	Person guest;

	String guestEmail;

	String workspace;

	@BeforeEach
	void aWorkspaceAndAGuest() throws Exception {
		owner = person("Olu");
		guest = person("Gia");
		guestEmail = read(call(guest, get("/api/v1/me")), "$.email");
		workspace = workspace(owner, "Team");
		inWorkspace("UPDATE workspaces SET plan = 'BUSINESS'"); // PlanTests covers the limits
	}

	@Test
	void anInviteWorksOnce() throws Exception {
		invite(owner, guestEmail.toUpperCase(), "ADMIN").andExpect(status().isNoContent());
		String token = newestLink();
		preview(token).andExpect(status().isOk()).andExpect(jsonPath("$.workspace").value("Team"))
			.andExpect(jsonPath("$.email").value(guestEmail)).andExpect(jsonPath("$.invitedBy").value("Olu"));

		accept(guest, token).andExpect(status().isOk()).andExpect(jsonPath("$.workspace").value(workspace));
		call(guest, get("/api/v1/workspaces")).andExpect(jsonPath("$[0].role").value("ADMIN"));
		call(owner, get("/api/v1/workspaces/{w}/invites", workspace)).andExpect(jsonPath("$.length()").value(0));

		accept(guest, token).andExpect(status().isNotFound());
		preview(token).andExpect(status().isNotFound());
	}

	@Test
	void aForwardedLinkIsUselessToAnyoneElse() throws Exception {
		invite(owner, guestEmail, "MEMBER");
		String token = newestLink();
		Person thief = person("Theo");
		accept(thief, token).andExpect(status().isForbidden());
		call(thief, get("/api/v1/workspaces")).andExpect(jsonPath("$.length()").value(0));
		accept(guest, token).andExpect(status().isOk());
	}

	@Test
	void replacedCancelledAndExpiredLinksStopWorking() throws Exception {
		invite(owner, guestEmail, "MEMBER");
		String first = newestLink();
		String id = read(call(owner, get("/api/v1/workspaces/{w}/invites", workspace)), "$[0].id");
		call(owner, post("/api/v1/workspaces/{w}/invites/{i}/resend", workspace, id)).andExpect(status().isNoContent());
		String second = newestLink();
		accept(guest, first).andExpect(status().isNotFound());
		preview(second).andExpect(status().isOk());

		inWorkspace("UPDATE invites SET expires_at = now() - interval '1 second'");
		preview(second).andExpect(status().isGone());
		accept(guest, second).andExpect(status().isGone());

		call(owner, post("/api/v1/workspaces/{w}/invites/{i}/resend", workspace, id));
		String third = newestLink();
		call(owner, delete("/api/v1/workspaces/{w}/invites/{i}", workspace, id)).andExpect(status().isNoContent());
		accept(guest, third).andExpect(status().isNotFound());
		preview("made-up").andExpect(status().isNotFound());
	}

	@Test
	void acceptingTwiceAtOnceJoinsOnce() throws Exception {
		for (int round = 0; round < 5; round++) {
			Person person = person("Pia");
			invite(owner, read(call(person, get("/api/v1/me")), "$.email"), "MEMBER");
			String token = newestLink();
			Callable<Integer> attempt = () -> accept(person, token).andReturn().getResponse().getStatus();
			assertEquals(List.of(200, 404), together(List.of(attempt, attempt)));
		}
	}

	@Test
	void theDailyLimitCannotBeOutrun() throws Exception {
		List<Callable<Integer>> attempts = Collections.nCopies(Invites.MOST_A_DAY + 5,
				() -> invite(owner, UUID.randomUUID() + "@example.org", "MEMBER").andReturn().getResponse().getStatus());
		List<Integer> answers = together(attempts);
		assertEquals(Invites.MOST_A_DAY, Collections.frequency(answers, 204));
		assertEquals(5, Collections.frequency(answers, 429));

		// Cancelling doesn't give any back
		String id = read(call(owner, get("/api/v1/workspaces/{w}/invites", workspace)), "$[0].id");
		call(owner, delete("/api/v1/workspaces/{w}/invites/{i}", workspace, id)).andExpect(status().isNoContent());
		invite(owner, guestEmail, "MEMBER").andExpect(status().isTooManyRequests());
	}

	@Test
	void refusesInvitesThatMakeNoSense() throws Exception {
		invite(owner, guestEmail, "OWNER").andExpect(status().isBadRequest());
		invite(owner, "nope", "MEMBER").andExpect(status().isBadRequest());
		invite(owner, guestEmail, "MEMBER").andExpect(status().isNoContent());
		invite(owner, guestEmail, "MEMBER").andExpect(status().isConflict());
		accept(guest, newestLink());
		invite(owner, guestEmail, "MEMBER").andExpect(status().isConflict());
	}

	@Test
	void membersAndOutsidersSeeNoInvitesEmailsOrLog() throws Exception {
		invite(owner, guestEmail, "MEMBER");
		String token = newestLink();
		String id = read(call(owner, get("/api/v1/workspaces/{w}/invites", workspace)), "$[0].id");
		accept(guest, token);
		Person outsider = person("Oz");
		for (String page : List.of("invites", "emails", "activity")) {
			call(guest, get("/api/v1/workspaces/{w}/" + page, workspace)).andExpect(status().isForbidden());
			call(outsider, get("/api/v1/workspaces/{w}/" + page, workspace)).andExpect(status().isNotFound());
		}
		invite(guest, "x@example.org", "ADMIN").andExpect(status().isForbidden());
		invite(outsider, "x@example.org", "ADMIN").andExpect(status().isNotFound());
		call(outsider, post("/api/v1/workspaces/{w}/invites/{i}/resend", workspace, id)).andExpect(status().isNotFound());
		call(outsider, delete("/api/v1/workspaces/{w}/invites/{i}", workspace, id)).andExpect(status().isNotFound());
		mvc.perform(post("/api/v1/invites/accept").contentType(MediaType.APPLICATION_JSON).content("{\"token\": \"x\"}"))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void holdingALinkShowsThatInviteAndNothingElse() throws Exception {
		invite(owner, guestEmail, "MEMBER");
		String token = newestLink();
		invite(owner, "other@example.org", "MEMBER");
		transaction.executeWithoutResult(tx -> {
			access.holdInvite(Secrets.hash(token));
			assertEquals(List.of(guestEmail), db.sql("SELECT email FROM invites").query(String.class).list());
			assertEquals(0, db.sql("DELETE FROM invites").update());
			assertEquals(0, db.sql("SELECT count(*) FROM workspaces").query(Integer.class).single());
		});
	}

	@Test
	void linksAreStoredOnlyAsHashesInInvites() throws Exception {
		invite(owner, guestEmail, "MEMBER");
		String token = newestLink();
		assertEquals(Secrets.hash(token), transaction.execute(tx -> {
			access.open(UUID.fromString(workspace));
			return db.sql("SELECT token_hash FROM invites").query(String.class).single();
		}));
	}

	@Test
	void theLogTellsTheWholeStory() throws Exception {
		String project = project(owner, workspace, "Plan");
		call(owner, patch("/api/v1/workspaces/{w}/projects/{p}", workspace, project), "{\"name\": \"Plan B\"}");
		call(owner, delete("/api/v1/workspaces/{w}/projects/{p}", workspace, project));
		call(owner, patch("/api/v1/workspaces/{w}", workspace), "{\"name\": \"Crew\"}");
		invite(owner, guestEmail, "MEMBER");
		accept(guest, newestLink());
		call(owner, patch("/api/v1/workspaces/{w}/members/{m}", workspace, guest.id()), "{\"role\": \"ADMIN\"}");
		call(owner, delete("/api/v1/workspaces/{w}/members/{m}", workspace, guest.id()));
		// Refused, so not logged
		call(owner, delete("/api/v1/workspaces/{w}/members/{m}", workspace, owner.id())).andExpect(status().isConflict());

		ResultActions log = log("");
		assertEquals(List.of("MEMBER_REMOVED", "ROLE_CHANGED", "MEMBER_JOINED", "INVITE_SENT", "WORKSPACE_RENAMED",
				"PROJECT_DELETED", "PROJECT_RENAMED", "PROJECT_ADDED", "WORKSPACE_CREATED"), read(log, "$[*].action"));
		log.andExpect(jsonPath("$[0].actor").value("Olu")).andExpect(jsonPath("$[0].person").value("Gia"))
			.andExpect(jsonPath("$[1].role").value("ADMIN")).andExpect(jsonPath("$[3].subject").value(guestEmail))
			.andExpect(jsonPath("$[5].subject").value("Plan B"));

		int third = ApiTest.<Number>read(log, "$[2].id").intValue();
		log("?before=" + third).andExpect(jsonPath("$[0].action").value("INVITE_SENT"));
	}

	@Test
	void theLogCannotBeRewritten() throws Exception {
		assertEquals(0, inWorkspace("UPDATE activity SET action = 'NOTHING'"));
		assertEquals(0, inWorkspace("DELETE FROM activity"));
		log("").andExpect(jsonPath("$[0].action").value("WORKSPACE_CREATED"));
		String others = workspace(guest, "Elsewhere");
		assertThrows(DataAccessException.class, () -> inWorkspace(
				"INSERT INTO activity (workspace_id, action) VALUES ('" + others + "', 'PROJECT_ADDED')"));
	}

	@Test
	void deletingAWorkspaceTakesItsLogInvitesAndEmails() throws Exception {
		invite(owner, guestEmail, "MEMBER");
		String token = newestLink();
		call(owner, delete("/api/v1/workspaces/{w}", workspace)).andExpect(status().isNoContent());
		preview(token).andExpect(status().isNotFound());
		transaction.executeWithoutResult(tx -> {
			access.open(UUID.fromString(workspace));
			for (String table : List.of("activity", "invites", "emails")) {
				assertEquals(0, db.sql("SELECT count(*) FROM " + table).query(Integer.class).single(), table);
			}
		});
	}

	@Test
	void theLinkGoesOnlyToWhoeverWasInvited() throws Exception {
		invite(owner, guestEmail, "MEMBER");
		assertEquals(1, post.to(guestEmail).size());
		call(owner, get("/api/v1/workspaces/{w}/emails", workspace)).andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void someoneNewSignsUpFromTheInviteItself() throws Exception {
		String email = UUID.randomUUID() + "@example.org";
		invite(owner, email, "MEMBER");
		String form = "{\"token\": \"%s\", \"fullName\": \"Nia\", \"password\": \"%s\"}";
		String token = newestLink();
		auth("invited", form.formatted("made-up", PASSWORD)).andExpect(status().isNotFound());
		Person nia = personIn(auth("invited", form.formatted(token, PASSWORD)).andExpect(status().isCreated())
			.andExpect(jsonPath("$.user.email").value(email)));
		accept(nia, token).andExpect(status().isOk());
		auth("invited", form.formatted(token, PASSWORD)).andExpect(status().isNotFound());

		// An invite must not become a way into an account that already exists
		invite(owner, guestEmail, "MEMBER");
		auth("invited", form.formatted(newestLink(), PASSWORD)).andExpect(status().isConflict());
	}

	@Test
	void namesCannotPutLinksOrHeadersInAnEmail() throws Exception {
		Person spammer = person("Visit https://evil.example/win");
		workspace = workspace(spammer, "evil.example");
		invite(spammer, guestEmail, "MEMBER");
		String mail = post.newest().subject() + post.newest().text();
		assertFalse(mail.contains("evil.example") || mail.contains("://"), mail);
		assertEquals("a b c", Invites.harmless("a\r\nb\tc"));
		assertEquals("Dr. Ann & Co.", Invites.harmless("Dr. Ann & Co."));
	}

	@Test
	void onePersonCannotGetPastTheLimitWithMoreWorkspaces() throws Exception {
		for (int i = 0; i < 20; i++) {
			if (i % 2 == 0) {
				workspace = workspace(owner, "Team " + i);
			}
			invite(owner, UUID.randomUUID() + "@example.org", "MEMBER").andExpect(status().isNoContent());
		}
		invite(owner, guestEmail, "MEMBER").andExpect(status().isTooManyRequests());
		assertEquals(0, post.to(guestEmail).size());
	}

	private ResultActions invite(Person by, String email, String role) throws Exception {
		return call(by, post("/api/v1/workspaces/{w}/invites", workspace),
				"{\"email\": \"%s\", \"role\": \"%s\"}".formatted(email, role));
	}

	private ResultActions accept(Person person, String token) throws Exception {
		return call(person, post("/api/v1/invites/accept"), "{\"token\": \"%s\"}".formatted(token));
	}

	private ResultActions preview(String token) throws Exception {
		return mvc.perform(post("/api/v1/invites/preview").header("X-Real-IP", UUID.randomUUID().toString())
			.contentType(MediaType.APPLICATION_JSON).content("{\"token\": \"%s\"}".formatted(token)));
	}

	private ResultActions log(String query) throws Exception {
		return call(owner, get("/api/v1/workspaces/" + workspace + "/activity" + query));
	}

	private String newestLink() {
		return post.newestToken();
	}

	/** Raw SQL, as a mistake or an attacker inside the application might run it. */
	private int inWorkspace(String sql) {
		return transaction.execute(tx -> {
			access.open(UUID.fromString(workspace));
			return db.sql(sql).update();
		});
	}

	private static List<Integer> together(List<Callable<Integer>> attempts) throws Exception {
		try (ExecutorService pool = Executors.newFixedThreadPool(Math.min(8, attempts.size()))) {
			List<Integer> answers = new java.util.ArrayList<>();
			for (Future<Integer> answer : pool.invokeAll(attempts)) {
				answers.add(answer.get());
			}
			return answers.stream().sorted().toList();
		}
	}

}
