package dev.ikechi.launchkit.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import dev.ikechi.launchkit.mail.FakePost;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import dev.ikechi.launchkit.ApiTest;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class AuthTests extends ApiTest {

	@Autowired
	JdbcClient db;

	@Test
	void signUpThenSignIn() throws Exception {
		String email = UUID.randomUUID() + "@example.org";
		register(email.toUpperCase(), 8000).andExpect(status().isNoContent());
		assertTrue(users.byEmail(email).isEmpty()); // no account until the link is used
		String link = FakePost.token(post.to(email).getFirst());
		ResultActions confirmed = confirm(link).andExpect(status().isCreated()).andExpect(jsonPath("$.user.email").value(email))
			.andExpect(jsonPath("$.passwordHash").doesNotExist());
		String cookie = confirmed.andReturn().getResponse().getHeader(HttpHeaders.SET_COOKIE);
		assertTrue(cookie.contains("HttpOnly") && cookie.contains("Secure") && cookie.contains("SameSite=Strict"), cookie);
		confirm(link).andExpect(status().isGone());

		login(email, PASSWORD).andExpect(status().isOk());
		login(email, "wrong horse battery").andExpect(status().isUnauthorized());
		login("nobody-" + email, PASSWORD).andExpect(status().isUnauthorized());
	}

	@Test
	void nobodyLearnsWhoHasAnAccount() throws Exception {
		String email = UUID.randomUUID() + "@example.org";
		signUp(email);
		register(email, 8000).andExpect(status().isNoContent());
		assertTrue(post.newest().subject().startsWith("You already have"));
		assertFalse(post.newest().link().contains("#"));
		auth("forgot", "{\"email\": \"%s\"}".formatted(email)).andExpect(status().isNoContent());
		String stranger = UUID.randomUUID() + "@example.org";
		auth("forgot", "{\"email\": \"%s\"}".formatted(stranger)).andExpect(status().isNoContent());
		assertEquals(0, post.to(stranger).size());
	}

	@Test
	void turnsAwayBotsAndBadInput() throws Exception {
		register(UUID.randomUUID() + "@example.org", 900).andExpect(status().isBadRequest());
		register("nope", 8000).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.email").exists());
		auth("confirm", "{\"token\": \"x\", \"password\": \"short\", \"fullName\": \"\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.password").exists());
	}

	@Test
	void aForgottenPasswordIsReplacedAndOldSessionsEnd() throws Exception {
		String email = UUID.randomUUID() + "@example.org";
		Cookie old = cookieOf(signUp(email));
		String forgot = "{\"email\": \"%s\"}".formatted(email);
		auth("forgot", forgot);
		String first = post.newestToken();
		auth("forgot", forgot);
		String second = post.newestToken();
		String form = "{\"token\": \"%s\", \"password\": \"a brand new password\"}";
		auth("reset", form.formatted(first)).andExpect(status().isGone()); // replaced
		confirm(second).andExpect(status().isGone()); // for something else
		auth("reset", form.formatted(second)).andExpect(status().isOk());
		auth("reset", form.formatted(second)).andExpect(status().isGone());
		refresh(old).andExpect(status().isUnauthorized());
		login(email, PASSWORD).andExpect(status().isUnauthorized());
		login(email, "a brand new password").andExpect(status().isOk());

		auth("forgot", forgot);
		db.sql("UPDATE email_links SET expires_at = now() WHERE email = :email").param("email", email).update();
		auth("reset", form.formatted(post.newestToken())).andExpect(status().isGone());
	}

	@Test
	void oneAddressIsNotFloodedAndItsLastLinkKeepsWorking() throws Exception {
		String email = UUID.randomUUID() + "@example.org";
		for (int i = 0; i < 8; i++) {
			register(email, 8000).andExpect(status().isNoContent());
		}
		assertEquals(5, post.to(email).size());
		confirm(FakePost.token(post.to(email).getLast())).andExpect(status().isCreated());
	}

	@Test
	void saysSoWhenNoEmailCanBeSent() throws Exception {
		String email = UUID.randomUUID() + "@example.org";
		post.ready = false;
		try {
			register(email, 8000).andExpect(status().isServiceUnavailable());
		}
		finally {
			post.ready = true;
		}
		db.sql("INSERT INTO sent_emails (recipient, at) SELECT 'full', now() FROM generate_series(1, :n)").param("n", MOST_EMAILS).update();
		try {
			register(email, 8000).andExpect(status().isServiceUnavailable());
		}
		finally {
			db.sql("DELETE FROM sent_emails WHERE recipient = 'full'").update();
		}
		assertEquals(0, post.to(email).size());
	}

	@Test
	void aReplayedRefreshCookieEndsTheSession() throws Exception {
		Cookie first = cookieOf(signUp(UUID.randomUUID() + "@example.org"));
		Cookie second = cookieOf(refresh(first).andExpect(status().isOk()));
		refresh(first).andExpect(status().isUnauthorized());
		refresh(second).andExpect(status().isUnauthorized()).andExpect(cookie().maxAge(RefreshCookie.NAME, 0));
	}

	@Test
	void signingOutEndsTheSession() throws Exception {
		Cookie session = cookieOf(signUp(UUID.randomUUID() + "@example.org"));
		mvc.perform(post("/api/v1/auth/logout").cookie(session)).andExpect(status().isNoContent());
		refresh(session).andExpect(status().isUnauthorized());
	}

	@Test
	void needsAValidToken() throws Exception {
		mvc.perform(get("/api/v1/workspaces")).andExpect(status().isUnauthorized());
		call(new Person(1, "not.a.token"), get("/api/v1/me")).andExpect(status().isUnauthorized());
		call(person("Zoe"), get("/api/v1/me")).andExpect(jsonPath("$.fullName").value("Zoe"));
		mvc.perform(get("/api/health")).andExpect(status().isOk());
	}

	@Test
	void guessingPasswordsIsSlowedDown() throws Exception {
		String guess = "{\"email\": \"a@example.org\", \"password\": \"guess\"}";
		for (int i = 0; i < 10; i++) {
			send("login", guess, "198.51.100.7").andExpect(status().isUnauthorized());
		}
		// One guess comes back every 6 seconds, so a slow machine may be allowed a few more
		int answer = 401;
		for (int i = 0; i < 10 && answer == 401; i++) {
			answer = send("login", guess, "198.51.100.7").andReturn().getResponse().getStatus();
		}
		assertEquals(429, answer);
	}

	private ResultActions register(String email, int millis) throws Exception {
		return auth("register", "{\"email\": \"%s\", \"formElapsedMs\": %d}".formatted(email, millis));
	}

	private ResultActions confirm(String token) throws Exception {
		return auth("confirm", "{\"token\": \"%s\", \"fullName\": \"Jamie\", \"password\": \"%s\"}".formatted(token, PASSWORD));
	}

	private ResultActions login(String email, String password) throws Exception {
		return send("login", "{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, password),
				UUID.randomUUID().toString());
	}

	private ResultActions send(String path, String json, String from) throws Exception {
		return mvc.perform(post("/api/v1/auth/" + path).header("X-Real-IP", from).contentType(MediaType.APPLICATION_JSON)
			.content(json));
	}

	private ResultActions refresh(Cookie cookie) throws Exception {
		return mvc.perform(post("/api/v1/auth/refresh").cookie(cookie));
	}

	private static Cookie cookieOf(ResultActions result) {
		return new Cookie(RefreshCookie.NAME, result.andReturn().getResponse().getCookie(RefreshCookie.NAME).getValue());
	}

}
