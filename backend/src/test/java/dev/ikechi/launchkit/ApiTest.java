package dev.ikechi.launchkit;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import dev.ikechi.launchkit.auth.AccessTokenService;
import dev.ikechi.launchkit.mail.FakePost;
import dev.ikechi.launchkit.plan.FakePayments;
import dev.ikechi.launchkit.user.User;
import dev.ikechi.launchkit.user.Users;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** The whole application on a real database, with helpers for signed-in requests. */
@Import({ Database.class, FakePayments.class, FakePost.class })
@SpringBootTest(properties = { "app.stripe.webhook-secret=" + ApiTest.WEBHOOK_SECRET, "app.mail.enabled=false",
		"app.mail.most-a-day=" + ApiTest.MOST_EMAILS })
@AutoConfigureMockMvc
public abstract class ApiTest {

	/** Made up, for signing messages the way Stripe does. */
	protected static final String WEBHOOK_SECRET = "whsec_for_tests";

	protected static final int MOST_EMAILS = 1000;

	@Autowired
	protected MockMvc mvc;

	@Autowired
	protected FakePost post;

	@Autowired
	protected Users users;

	@Autowired
	private AccessTokenService tokens;

	public record Person(long id, String token) {
	}

	/** New on every call, so tests share nothing. */
	protected Person person(String name) {
		User user = users.add(UUID.randomUUID() + "@example.org", null, name);
		return new Person(user.id(), tokens.issue(user).value());
	}

	protected static final String PASSWORD = "correct horse battery";

	/** Signs up through the emailed link. The answer signs them in. */
	protected ResultActions signUp(String email) throws Exception {
		auth("register", "{\"email\": \"%s\", \"formElapsedMs\": 8000}".formatted(email));
		return auth("confirm", "{\"token\": \"%s\", \"fullName\": \"Jamie\", \"password\": \"%s\"}".formatted(post.newestToken(), PASSWORD));
	}

	protected ResultActions auth(String path, String json) throws Exception {
		return mvc.perform(post("/api/v1/auth/" + path).header("X-Real-IP", UUID.randomUUID().toString())
			.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	protected static Person personIn(ResultActions signedIn) throws Exception {
		return new Person(ApiTest.<Number>read(signedIn, "$.user.id").longValue(), read(signedIn, "$.accessToken"));
	}

	/** Each call comes from a new address, so rate limits don't carry over between tests. */
	protected ResultActions call(Person person, MockHttpServletRequestBuilder request) throws Exception {
		return mvc.perform(request.header("X-Real-IP", UUID.randomUUID().toString())
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + person.token()));
	}

	protected ResultActions call(Person person, MockHttpServletRequestBuilder request, String json) throws Exception {
		return call(person, request.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	protected String workspace(Person owner, String name) throws Exception {
		return read(call(owner, post("/api/v1/workspaces"), "{\"name\": \"%s\"}".formatted(name)), "$.id");
	}

	protected String project(Person person, String workspace, String name) throws Exception {
		return read(call(person, post("/api/v1/workspaces/{w}/projects", workspace), "{\"name\": \"%s\"}".formatted(name)),
				"$.id");
	}

	protected static <T> T read(ResultActions result, String path) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
	}

}
