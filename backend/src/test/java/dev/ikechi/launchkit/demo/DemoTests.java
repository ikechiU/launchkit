package dev.ikechi.launchkit.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import dev.ikechi.launchkit.ApiTest;
import dev.ikechi.launchkit.auth.RefreshCookie;
import dev.ikechi.launchkit.plan.FakePayments;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.ResultActions;

class DemoTests extends ApiTest {

	@Autowired
	JdbcClient db;

	@Autowired
	Demos demos;

	@Autowired
	FakePayments bank;

	/** A visitor's browser. */
	class Visitor {

		Person me;

		Cookie cookie;

		Visitor() throws Exception {
			enter(mvc.perform(post("/api/v1/auth/demo").header("X-Real-IP", UUID.randomUUID().toString())).andExpect(status().isCreated()));
		}

		void enter(ResultActions signedIn) throws Exception {
			me = new Person(ApiTest.<Number>read(signedIn, "$.user.id").longValue(), read(signedIn, "$.accessToken"));
			cookie = signedIn.andReturn().getResponse().getCookie(RefreshCookie.NAME);
		}

		/** @param index 0 for the owner, 1 for the admin, 2 for the member */
		long person(int index) throws Exception {
			return ApiTest.<Number>read(call(me, get("/api/v1/demo")), "$.people[" + index + "].id").longValue();
		}

		ResultActions become(long person) throws Exception {
			return mvc.perform(post("/api/v1/auth/demo/people/{p}", person).cookie(cookie));
		}

		String studio() throws Exception {
			return ApiTest.<List<String>>read(call(me, get("/api/v1/workspaces")), "$[?(@.name == 'Harbour Studio')].id").getFirst();
		}

	}

	@Test
	void startsFilledInWithTheVisitorAsOwner() throws Exception {
		Visitor visitor = new Visitor();
		call(visitor.me, get("/api/v1/workspaces")).andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].name").value("Harbour Studio")).andExpect(jsonPath("$[0].role").value("OWNER"))
			.andExpect(jsonPath("$[1].role").value("MEMBER"));
		String studio = visitor.studio();
		call(visitor.me, get("/api/v1/workspaces/{w}/projects", studio)).andExpect(jsonPath("$.length()").value(2));
		call(visitor.me, get("/api/v1/workspaces/{w}/members", studio)).andExpect(jsonPath("$.length()").value(3));
		call(visitor.me, get("/api/v1/workspaces/{w}/emails", studio)).andExpect(jsonPath("$.length()").value(1));
		// Room to try an invite and a project before the Free plan is full
		call(visitor.me, get("/api/v1/workspaces/{w}/plan", studio)).andExpect(jsonPath("$.plan").value("FREE"))
			.andExpect(jsonPath("$.members").value(3)).andExpect(jsonPath("$.invites").value(1));
		List<String> times = read(call(visitor.me, get("/api/v1/workspaces/{w}/activity", studio)), "$[*].at");
		assertEquals(8, times.size());
		assertEquals(times.stream().map(java.time.OffsetDateTime::parse).sorted(java.util.Comparator.reverseOrder()).toList(),
				times.stream().map(java.time.OffsetDateTime::parse).toList());
		call(visitor.me, get("/api/v1/me")).andExpect(jsonPath("$.demo").value(true));
	}

	@Test
	void visitorsNeverMeet() throws Exception {
		Visitor one = new Visitor();
		Visitor two = new Visitor();
		assertNotEquals(one.studio(), two.studio());
		call(one.me, get("/api/v1/workspaces/{w}/projects", two.studio())).andExpect(status().isNotFound());
		one.become(two.person(1)).andExpect(status().isNotFound());
	}

	@Test
	void switchingChangesWhatIsAllowed() throws Exception {
		Visitor visitor = new Visitor();
		String studio = visitor.studio();
		Cookie asOwner = visitor.cookie;
		visitor.enter(visitor.become(visitor.person(2)).andExpect(status().isOk()));
		call(visitor.me, get("/api/v1/workspaces/{w}/projects", studio)).andExpect(status().isOk());
		call(visitor.me, get("/api/v1/workspaces/{w}/activity", studio)).andExpect(status().isForbidden());
		// The owner's session ended with the switch
		mvc.perform(post("/api/v1/auth/refresh").cookie(asOwner)).andExpect(status().isUnauthorized());

		visitor.enter(visitor.become(visitor.person(1)).andExpect(status().isOk()));
		call(visitor.me, get("/api/v1/workspaces")).andExpect(jsonPath("$.length()").value(1));
		call(visitor.me, get("/api/v1/workspaces/{w}/activity", studio)).andExpect(status().isOk());
		visitor.enter(visitor.become(visitor.person(0)).andExpect(status().isOk()));
	}

	@Test
	void nobodyBecomesSomeoneTheyShouldNotBe() throws Exception {
		Visitor visitor = new Visitor();
		Person real = person("Real");
		visitor.become(real.id()).andExpect(status().isNotFound());
		visitor.become(visitor.person(1)).andExpect(status().isOk()); // a refused switch didn't end the session

		Visitor other = new Visitor();
		long target = other.person(0);
		mvc.perform(post("/api/v1/auth/demo/people/{p}", target)).andExpect(status().isUnauthorized());
		Cookie realCookie = signUp(UUID.randomUUID() + "@example.org").andReturn().getResponse().getCookie(RefreshCookie.NAME);
		mvc.perform(post("/api/v1/auth/demo/people/{p}", target).cookie(realCookie)).andExpect(status().isNotFound());
		mvc.perform(post("/api/v1/auth/demo/people/{p}", real.id()).cookie(realCookie)).andExpect(status().isNotFound());
		call(real, get("/api/v1/demo")).andExpect(status().isNotFound());
	}

	@Test
	void demoPeopleCannotJoinRealWorkspaces() throws Exception {
		Visitor visitor = new Visitor();
		Person owner = person("Olu");
		String workspace = workspace(owner, "Real");
		String email = read(call(visitor.me, get("/api/v1/me")), "$.email");
		call(owner, post("/api/v1/workspaces/{w}/invites", workspace), "{\"email\": \"%s\", \"role\": \"ADMIN\"}".formatted(email))
			.andExpect(status().isNoContent());
		call(visitor.me, post("/api/v1/invites/accept"), "{\"token\": \"%s\"}".formatted(post.newestToken()))
			.andExpect(status().isForbidden());
	}

	@Test
	void anInviteInADemoIsAcceptedByBecomingThatPerson() throws Exception {
		Visitor visitor = new Visitor();
		String studio = visitor.studio();
		// An address that belongs to someone real, who must not notice
		String email = UUID.randomUUID() + "@example.org";
		signUp(email);
		int mails = post.to(email).size();
		call(visitor.me, post("/api/v1/workspaces/{w}/invites", studio), "{\"email\": \"%s\", \"role\": \"ADMIN\"}".formatted(email))
			.andExpect(status().isNoContent());
		assertEquals(mails, post.to(email).size());

		String token = linkIn(visitor, studio);
		auth("invited", "{\"token\": \"%s\", \"fullName\": \"X\", \"password\": \"%s\"}".formatted(token, PASSWORD)).andExpect(status().isForbidden());
		String join = "{\"token\": \"%s\"}".formatted(token);
		Cookie before = visitor.cookie;
		visitor.enter(mvc.perform(post("/api/v1/auth/demo/join").cookie(before).contentType("application/json").content(join))
			.andExpect(status().isOk()).andExpect(jsonPath("$.user.demo").value(true)));
		mvc.perform(post("/api/v1/auth/refresh").cookie(before)).andExpect(status().isUnauthorized());
		call(visitor.me, get("/api/v1/workspaces")).andExpect(jsonPath("$[0].role").value("ADMIN"));
		call(visitor.me, get("/api/v1/demo")).andExpect(jsonPath("$.people.length()").value(4));
		auth("demo/join", join).andExpect(status().isNotFound());

		// The real person still signs in to their own account
		auth("login", "{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, PASSWORD)).andExpect(jsonPath("$.user.demo").value(false));
	}

	@Test
	void aRealInviteCannotBeUsedAsADemo() throws Exception {
		Person owner = person("Olu");
		call(owner, post("/api/v1/workspaces/{w}/invites", workspace(owner, "Real")), "{\"email\": \"a@example.org\", \"role\": \"ADMIN\"}");
		auth("demo/join", "{\"token\": \"%s\"}".formatted(post.newestToken())).andExpect(status().isForbidden());
	}

	@Test
	void afterTwoDaysEverythingGoesAndNothingElse() throws Exception {
		Visitor old = new Visitor();
		Visitor fresh = new Visitor();
		Person real = person("Real");
		String realWorkspace = workspace(real, "Stays");
		String extra = workspace(old.me, "Made by the visitor");
		String url = read(call(old.me, post("/api/v1/workspaces/{w}/plan", extra), "{\"plan\": \"PRO\"}"), "$.url");
		assertTrue(bank.pay(url));
		String customer = bank.customerOf(extra);

		demos.deleteExpired();
		call(old.me, get("/api/v1/workspaces")).andExpect(jsonPath("$.length()").value(3));

		expire(old);
		demos.deleteExpired();
		call(old.me, get("/api/v1/me")).andExpect(status().isUnauthorized());
		mvc.perform(post("/api/v1/auth/refresh").cookie(old.cookie)).andExpect(status().isUnauthorized());
		assertFalse(bank.isCustomer(customer));
		assertFalse(users.exists(old.me.id()));

		call(fresh.me, get("/api/v1/workspaces")).andExpect(jsonPath("$.length()").value(2));
		call(real, get("/api/v1/workspaces/{w}/projects", realWorkspace)).andExpect(status().isOk());
	}

	@Test
	void aFailureAtStripeIsTriedAgainAndDoesNotHoldUpOthers() throws Exception {
		Visitor stuck = new Visitor();
		Visitor fine = new Visitor();
		String studio = stuck.studio();
		bank.pay(read(call(stuck.me, post("/api/v1/workspaces/{w}/plan", studio), "{\"plan\": \"PRO\"}"), "$.url"));
		expire(stuck);
		expire(fine);
		bank.down = true;
		try {
			demos.deleteExpired();
		}
		finally {
			bank.down = false;
		}
		assertTrue(users.exists(stuck.me.id()));
		assertFalse(users.exists(fine.me.id()));
		demos.deleteExpired();
		assertFalse(users.exists(stuck.me.id()));
	}

	private String linkIn(Visitor visitor, String workspace) throws Exception {
		String link = read(call(visitor.me, get("/api/v1/workspaces/{w}/emails", workspace)), "$[0].link");
		return link.substring(link.indexOf('#') + 1);
	}

	private void expire(Visitor visitor) {
		db.sql("UPDATE demos SET expires_at = now() - interval '1 second' WHERE id = (SELECT demo_id FROM users WHERE id = :id)")
			.param("id", visitor.me.id()).update();
	}

}
