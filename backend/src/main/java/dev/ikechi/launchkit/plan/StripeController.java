package dev.ikechi.launchkit.plan;

import java.nio.charset.StandardCharsets;

import com.stripe.exception.SignatureVerificationException;
import com.stripe.net.Webhook;
import dev.ikechi.launchkit.web.ApiProblemException;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Messages from Stripe. The signature is checked before a single field is read. */
@RestController
@Hidden
class StripeController {

	/** Older messages are refused, so a recorded one can't be played back later. */
	private static final long FIVE_MINUTES = 300;

	private final Billing billing;

	private final String secret;

	private final JsonMapper json = JsonMapper.builder().build();

	StripeController(Billing billing, @Value("${app.stripe.webhook-secret}") String secret) {
		this.billing = billing;
		this.secret = secret;
	}

	/** Anything but a 2xx makes Stripe send the message again later. */
	@PostMapping("/api/v1/stripe/webhook")
	void receive(@RequestBody byte[] body, @RequestHeader(name = "Stripe-Signature", defaultValue = "") String signature) {
		String message = new String(body, StandardCharsets.UTF_8);
		if (secret.isBlank() || !signed(message, signature)) {
			throw new ApiProblemException(HttpStatus.BAD_REQUEST, "Not from Stripe", "The signature is missing, wrong or too old.");
		}
		JsonNode event = json.readTree(message);
		if (event.path("type").asString("").startsWith("customer.subscription.")) {
			billing.changedAtStripe(event.path("data").path("object").path("customer").asString(""));
		}
	}

	private boolean signed(String message, String signature) {
		try {
			return Webhook.Signature.verifyHeader(message, signature, secret, FIVE_MINUTES);
		}
		catch (SignatureVerificationException ex) {
			return false;
		}
	}

}
