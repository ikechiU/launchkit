package dev.ikechi.launchkit.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import dev.ikechi.launchkit.ApiTest;
import dev.ikechi.launchkit.auth.RefreshCookie;
import dev.ikechi.launchkit.plan.FakePayments;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.ResultActions;

class AccountTests extends ApiTest {

	@Autowired
	Accounts accounts;

	@Autowired
	JdbcClient db;

	@Autowired
	FakePayments bank;

	String email;

	Person me;

	Cookie session;

	@BeforeEach
	void anAccount() throws Exception {
		email = UUID.randomUUID() + "@example.org";
		ResultActions signedUp = signUp(email);
		me = personIn(signedUp);
		session = signedUp.andReturn().getResponse().getCookie(RefreshCookie.NAME);
	}

	@Test
	void deletingAnAccountTakesWhatIsOnlyTheirs() throws Exception {
		String mine = workspace(me, "Mine");
		assertTrue(bank.pay(read(call(me, post("/api/v1/workspaces/{w}/plan", mine), "{\"plan\": \"PRO\"}"), "$.url")));
		String customer = bank.customerOf(mine);
		Person owner = person("Olu");
		String shared = workspace(owner, "Shared");
		join(owner, shared, me, email);

		delete("not my password").andExpect(status().isForbidden());
		assertTrue(users.exists(me.id()));
		delete(PASSWORD).andExpect(status().isNoContent()).andExpect(cookie().maxAge(RefreshCookie.NAME, 0));

		assertFalse(users.exists(me.id()));
		assertFalse(bank.isCustomer(customer));
		mvc.perform(post("/api/v1/auth/refresh").cookie(session)).andExpect(status().isUnauthorized());
		call(me, post("/api/v1/workspaces"), "{\"name\": \"Ghost\"}").andExpect(status().isUnauthorized());
		call(owner, get("/api/v1/workspaces/{w}/members", shared)).andExpect(jsonPath("$.length()").value(1));
		call(owner, get("/api/v1/workspaces/{w}/activity", shared)).andExpect(jsonPath("$[0].action").value("MEMBER_LEFT"))
			.andExpect(jsonPath("$[0].actor").isEmpty());
		signUp(email).andExpect(status().isCreated()); // the address is free again
	}

	@Test
	void aWorkspaceOthersUseIsNotLeftWithoutAnOwner() throws Exception {
		String alone = workspace(me, "Alone");
		String team = workspace(me, "Team");
		String friendEmail = UUID.randomUUID() + "@example.org";
		Person friend = personIn(signUp(friendEmail));
		join(me, team, friend, friendEmail);
		delete(PASSWORD).andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("Team")));
		call(me, get("/api/v1/workspaces/{w}/projects", alone)).andExpect(status().isOk()); // nothing was half done

		call(me, patch("/api/v1/workspaces/{w}/members/{m}", team, friend.id()), "{\"role\": \"OWNER\"}");
		delete(PASSWORD).andExpect(status().isNoContent());
		call(friend, get("/api/v1/workspaces")).andExpect(jsonPath("$[0].role").value("OWNER"));
	}

	@Test
	void ifStripeFailsNothingIsDeleted() throws Exception {
		String mine = workspace(me, "Mine");
		bank.pay(read(call(me, post("/api/v1/workspaces/{w}/plan", mine), "{\"plan\": \"PRO\"}"), "$.url"));
		bank.down = true;
		try {
			delete(PASSWORD).andExpect(status().isBadGateway());
		}
		finally {
			bank.down = false;
		}
		call(me, get("/api/v1/workspaces")).andExpect(jsonPath("$.length()").value(1));
		delete(PASSWORD).andExpect(status().isNoContent());
	}

	@Test
	void unusedAccountsAreWarnedAndDeletedAWeekLater() throws Exception {
		String mine = workspace(me, "Mine");
		unusedFor(22);
		accounts.tidy();
		assertEquals(1, post.to(email).size()); // only the sign-up

		unusedFor(40);
		accounts.tidy();
		accounts.tidy();
		assertEquals(2, post.to(email).size());
		assertTrue(post.to(email).getLast().subject().contains("deleted in 7 days"));
		assertTrue(users.exists(me.id())); // never without the notice, however long unused

		warned(6);
		accounts.tidy();
		assertTrue(users.exists(me.id()));
		warned(8);
		accounts.tidy();
		assertFalse(users.exists(me.id()));
		assertEquals(0, db.sql("SELECT count(*) FROM memberships WHERE workspace_id = :id").param("id", UUID.fromString(mine))
			.query(Integer.class).single());
	}

	@Test
	void comingBackKeepsTheAccount() throws Exception {
		unusedFor(40);
		accounts.tidy();
		warned(8);
		mvc.perform(post("/api/v1/auth/refresh").cookie(session)).andExpect(status().isOk());
		accounts.tidy();
		assertTrue(users.exists(me.id()));
	}

	@Test
	void anUnusedOwnersTeamGoesToTheAdminNotTheOldestMember() throws Exception {
		String team = workspace(me, "Team");
		Person[] people = new Person[2];
		for (int i = 0; i < 2; i++) {
			String address = UUID.randomUUID() + "@example.org";
			people[i] = personIn(signUp(address));
			join(me, team, people[i], address);
		}
		call(me, patch("/api/v1/workspaces/{w}/members/{m}", team, people[1].id()), "{\"role\": \"ADMIN\"}");
		unusedFor(40);
		warned(8);
		accounts.tidy();
		assertFalse(users.exists(me.id()));
		call(people[0], get("/api/v1/workspaces")).andExpect(jsonPath("$[0].role").value("MEMBER"));
		call(people[1], get("/api/v1/workspaces")).andExpect(jsonPath("$[0].role").value("OWNER"));
	}

	private ResultActions delete(String password) throws Exception {
		return call(me, post("/api/v1/me/delete"), "{\"password\": \"%s\"}".formatted(password));
	}

	private void join(Person owner, String workspace, Person guest, String address) throws Exception {
		call(owner, post("/api/v1/workspaces/{w}/invites", workspace), "{\"email\": \"%s\", \"role\": \"MEMBER\"}".formatted(address))
			.andExpect(status().isNoContent());
		call(guest, post("/api/v1/invites/accept"), "{\"token\": \"%s\"}".formatted(post.newestToken())).andExpect(status().isOk());
	}

	private void unusedFor(int days) {
		db.sql("UPDATE users SET last_seen_at = now() - make_interval(days => :days) WHERE id = :id").param("days", days)
			.param("id", me.id()).update();
	}

	private void warned(int daysAgo) {
		db.sql("UPDATE users SET warned_at = now() - make_interval(days => :days) WHERE id = :id").param("days", daysAgo)
			.param("id", me.id()).update();
	}

}
