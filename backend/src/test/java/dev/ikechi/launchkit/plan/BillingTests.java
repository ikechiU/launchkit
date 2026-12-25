package dev.ikechi.launchkit.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.stripe.net.Webhook;
import dev.ikechi.launchkit.ApiTest;
import dev.ikechi.launchkit.workspace.WorkspaceAccess;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

class BillingTests extends ApiTest {

	@Autowired
	FakePayments bank;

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
	}

	@AfterEach
	void cardWorksAgain() {
		bank.cardDeclined = false;
	}

	@Test
	void nothingChangesUntilItIsPaid() throws Exception {
		String url = choose("PRO");
		assertNotNull(url);
		stripeSays("customer.subscription.updated");
		planIs("FREE");

		assertTrue(bank.pay(url));
		stripeSays("customer.subscription.created");
		planIs("PRO").andExpect(jsonPath("$.paid.ending").value(false)).andExpect(jsonPath("$.paid.renewsAt").exists());
		assertEquals(List.of("PLAN_CHANGED", "WORKSPACE_CREATED"), log());
		call(owner, get("/api/v1/workspaces/{w}/activity", workspace)).andExpect(jsonPath("$[0].actor").value("Olu"));
	}

	@Test
	void comingBackFromThePageIsEnoughIfTheMessageIsLate() throws Exception {
		bank.pay(choose("BUSINESS"));
		call(owner, post("/api/v1/workspaces/{w}/plan/refresh", workspace)).andExpect(status().isNoContent());
		planIs("BUSINESS");
	}

	@Test
	void repeatedLateAndSwappedMessagesChangeNothing() throws Exception {
		pro();
		bank.end(customer());
		stripeSays("customer.subscription.deleted");
		// "created" and "updated" arrive after "deleted", twice each
		for (String late : List.of("created", "updated", "created", "updated")) {
			stripeSays("customer.subscription." + late);
		}
		planIs("FREE").andExpect(jsonPath("$.paid").isEmpty());
		assertEquals(List.of("PLAN_CHANGED", "PLAN_CHANGED", "WORKSPACE_CREATED"), log());
	}

	@Test
	void manyMessagesAtOnceAreOneChange() throws Exception {
		bank.pay(choose("PRO"));
		Callable<Integer> message = () -> send(event("customer.subscription.updated", customer())).andReturn().getResponse().getStatus();
		assertEquals(List.of(200, 200, 200, 200, 200, 200), together(List.of(message, message, message, message, message, message)));
		assertEquals(List.of("PLAN_CHANGED", "WORKSPACE_CREATED"), log());
	}

	@Test
	void forgedAndReplayedMessagesAreRefused() throws Exception {
		bank.pay(choose("PRO"));
		String event = event("customer.subscription.created", customer());
		long now = Instant.now().getEpochSecond();
		deliver(event, null).andExpect(status().isBadRequest());
		deliver(event, "t=" + now + ",v1=" + "0".repeat(64)).andExpect(status().isBadRequest());
		deliver(event, signature(event, now, "whsec_wrong")).andExpect(status().isBadRequest());
		deliver(event.replace("created", "updated"), signature(event, now, WEBHOOK_SECRET)).andExpect(status().isBadRequest());
		deliver(event, signature(event, now - 600, WEBHOOK_SECRET)).andExpect(status().isBadRequest());
		planIs("FREE");
	}

	@Test
	void otherPeoplesCustomersAndOddMessagesAreIgnored() throws Exception {
		send(event("customer.subscription.created", "cus_of_another_app")).andExpect(status().isOk());
		send(event("invoice.paid", "cus_of_another_app")).andExpect(status().isOk());
		send("{\"type\": \"customer.subscription.created\"}").andExpect(status().isOk());
	}

	@Test
	void twoOpenPagesCannotBothBePaid() throws Exception {
		String first = choose("PRO");
		String second = choose("BUSINESS");
		assertFalse(bank.pay(first));
		assertTrue(bank.pay(second));
		// Paid, but nobody has told us yet: choosing again must not open a page to pay twice
		assertNull(choose("BUSINESS"));
		planIs("BUSINESS");
	}

	@Test
	void choosingTwiceAtOnceLeavesOnePayablePage() throws Exception {
		List<String> urls = together(List.of(() -> choose("PRO"), () -> choose("PRO"), () -> choose("BUSINESS")));
		assertEquals(1, urls.stream().filter(bank::pay).count());
	}

	@Test
	void changesBetweenPaidPlansHappenAtOnce() throws Exception {
		pro();
		assertNull(choose("BUSINESS"));
		planIs("BUSINESS");
		bank.cardDeclined = true;
		assertNull(choose("BUSINESS")); // the same plan charges nothing
		change("PRO").andExpect(status().isPaymentRequired());
		planIs("BUSINESS");
	}

	@Test
	void goingBackToFreeKeepsThePaidMonth() throws Exception {
		pro();
		assertNull(choose("FREE"));
		planIs("PRO").andExpect(jsonPath("$.paid.ending").value(true));
		assertNull(choose("PRO")); // changed my mind
		planIs("PRO").andExpect(jsonPath("$.paid.ending").value(false));
		choose("FREE");
		bank.end(customer());
		stripeSays("customer.subscription.deleted");
		planIs("FREE");
		assertEquals(List.of("PLAN_CHANGED", "PLAN_CANCELLED", "PLAN_KEPT", "PLAN_CANCELLED", "PLAN_CHANGED", "WORKSPACE_CREATED"), log());

		assertTrue(bank.pay(choose("PRO"))); // and back again, as the same customer
		stripeSays("customer.subscription.created");
		planIs("PRO");
	}

	@Test
	void aFailedRenewalKeepsThePlanWhileStripeTriesAgain() throws Exception {
		pro();
		bank.put(customer(), Plan.PRO, false, true);
		stripeSays("customer.subscription.updated");
		planIs("PRO").andExpect(jsonPath("$.paid.pastDue").value(true));
		change("BUSINESS").andExpect(status().isConflict());
		assertNull(choose("FREE")); // leaving is always possible
	}

	@Test
	void deletingAWorkspaceStopsItsPayments() throws Exception {
		pro();
		String customer = customer();
		call(owner, delete("/api/v1/workspaces/{w}", workspace)).andExpect(status().isNoContent());
		assertFalse(bank.isCustomer(customer));
		send(event("customer.subscription.deleted", customer)).andExpect(status().isOk());

		workspace = workspace(owner, "Unpaid");
		String url = choose("PRO");
		call(owner, delete("/api/v1/workspaces/{w}", workspace)).andExpect(status().isNoContent());
		assertFalse(bank.pay(url));
	}

	@Test
	void onlyOwnersTouchMoney() throws Exception {
		pro();
		Person admin = person("Ada");
		transaction.executeWithoutResult(tx -> {
			access.open(UUID.fromString(workspace));
			db.sql("INSERT INTO memberships (workspace_id, user_id, role) VALUES (:w, :u, 'ADMIN')")
				.param("w", UUID.fromString(workspace)).param("u", admin.id()).update();
		});
		Person outsider = person("Oz");
		for (String page : List.of("", "/refresh", "/portal")) {
			String path = "/api/v1/workspaces/" + workspace + "/plan" + page;
			call(admin, post(path), "{\"plan\": \"BUSINESS\"}").andExpect(status().isForbidden());
			call(outsider, post(path), "{\"plan\": \"BUSINESS\"}").andExpect(status().isNotFound());
		}
		call(outsider, get("/api/v1/workspaces/{w}/plan", workspace)).andExpect(status().isNotFound());
		change("GOLD").andExpect(status().isBadRequest());
		planIs("PRO");
		call(owner, post("/api/v1/workspaces/{w}/plan/portal", workspace)).andExpect(jsonPath("$.url").value("https://pay.example.org/portal/" + customer()));
		call(owner, post("/api/v1/workspaces/{w}/plan/portal", workspace(owner, "Never paid"))).andExpect(status().isNotFound());
	}

	@Test
	void aCustomerNameShowsThatOneRowAndNothingElse() throws Exception {
		pro();
		String mine = customer();
		workspace = workspace(owner, "Other");
		pro();
		transaction.executeWithoutResult(tx -> {
			access.nameCustomer(mine);
			assertEquals(List.of(mine), db.sql("SELECT customer_id FROM billing").query(String.class).list());
			assertEquals(0, db.sql("UPDATE billing SET ending = true").update());
		});
	}

	private void pro() throws Exception {
		bank.pay(choose("PRO"));
		stripeSays("customer.subscription.created");
	}

	private String customer() {
		return bank.customerOf(workspace);
	}

	private ResultActions change(String plan) throws Exception {
		return call(owner, post("/api/v1/workspaces/{w}/plan", workspace), "{\"plan\": \"%s\"}".formatted(plan));
	}

	/** @return the page to pay on, or null if there is nothing to pay */
	private String choose(String plan) throws Exception {
		return read(change(plan).andExpect(status().isOk()), "$.url");
	}

	private ResultActions planIs(String plan) throws Exception {
		return call(owner, get("/api/v1/workspaces/{w}/plan", workspace)).andExpect(jsonPath("$.plan").value(plan));
	}

	private List<String> log() throws Exception {
		return read(call(owner, get("/api/v1/workspaces/{w}/activity", workspace)), "$[*].action");
	}

	private void stripeSays(String type) throws Exception {
		send(event(type, customer())).andExpect(status().isOk());
	}

	private static String event(String type, String customer) {
		return "{\"type\": \"%s\", \"data\": {\"object\": {\"customer\": \"%s\"}}}".formatted(type, customer);
	}

	private ResultActions send(String event) throws Exception {
		return deliver(event, signature(event, Instant.now().getEpochSecond(), WEBHOOK_SECRET));
	}

	private ResultActions deliver(String event, String signature) throws Exception {
		var request = post("/api/v1/stripe/webhook")
			.contentType(MediaType.APPLICATION_JSON).content(event);
		return mvc.perform(signature == null ? request : request.header("Stripe-Signature", signature));
	}

	private static String signature(String event, long at, String secret) throws Exception {
		return "t=" + at + ",v1=" + Webhook.Util.computeHmacSha256(secret, at + "." + event);
	}

	private static <T> List<T> together(List<Callable<T>> attempts) throws Exception {
		try (ExecutorService pool = Executors.newFixedThreadPool(attempts.size())) {
			List<T> answers = new java.util.ArrayList<>();
			for (Future<T> answer : pool.invokeAll(attempts)) {
				answers.add(answer.get());
			}
			return answers;
		}
	}

}
