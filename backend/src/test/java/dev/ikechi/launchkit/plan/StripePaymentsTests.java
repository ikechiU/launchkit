package dev.ikechi.launchkit.plan;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.OffsetDateTime;

import dev.ikechi.launchkit.plan.Payments.Subscription;
import dev.ikechi.launchkit.web.ApiProblemException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.testcontainers.containers.GenericContainer;

/**
 * Sends every request to Stripe's own test server, which refuses parameters the real API wouldn't take.
 * It answers with fixed examples, so what happens next is covered by BillingTests.
 */
class StripePaymentsTests {

	@Test
	void everyRequestIsOneStripeAccepts() {
		try (GenericContainer<?> server = new GenericContainer<>("stripe/stripe-mock:latest").withExposedPorts(12111)) {
			server.start();
			StripePayments stripe = new StripePayments("sk_test_123", "http://" + server.getHost() + ":" + server.getMappedPort(12111));
			Subscription pro = new Subscription("sub_1", "si_1", Plan.PRO, OffsetDateTime.now(), false, false);

			assertNotNull(stripe.createCustomer("w", "Team", "a@example.org"));
			assertNotNull(stripe.openCheckout("cus_1", Plan.PRO, "https://example.org/paid", "https://example.org/back").id());
			assertDoesNotThrow(() -> stripe.closeCheckout("cs_1"));
			assertDoesNotThrow(() -> stripe.changePlan(pro, Plan.BUSINESS));
			assertDoesNotThrow(() -> stripe.setEnding(pro, true));
			assertNotNull(stripe.portal("cus_1", "https://example.org/back"));
			assertDoesNotThrow(() -> stripe.deleteCustomer("cus_1"));
		}
	}

	@Test
	void refusesKeysThatCouldMoveRealMoney() {
		String live = "sk_" + "live_123";
		String message = assertThrows(IllegalStateException.class, () -> new StripePayments(live)).getMessage();
		assertFalse(message.contains(live));
		assertFalse(new StripePayments("").ready());
	}

	@Test
	void saysSoWhenStripeDoesNotAnswer() {
		StripePayments nobodyHome = new StripePayments("sk_test_123", "http://localhost:1");
		ApiProblemException problem = assertThrows(ApiProblemException.class, () -> nobodyHome.subscription("cus_1"));
		assertEquals(HttpStatus.BAD_GATEWAY, problem.status());
	}

}
