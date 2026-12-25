package dev.ikechi.launchkit.plan;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.stripe.StripeClient;
import com.stripe.exception.CardException;
import com.stripe.exception.InvalidRequestException;
import com.stripe.exception.StripeException;
import com.stripe.model.Price;
import com.stripe.model.SubscriptionItem;
import com.stripe.model.checkout.Session;
import com.stripe.param.CustomerCreateParams;
import com.stripe.param.PriceCreateParams;
import com.stripe.param.PriceListParams;
import com.stripe.param.SubscriptionListParams;
import com.stripe.param.SubscriptionUpdateParams;
import com.stripe.param.billingportal.ConfigurationCreateParams;
import com.stripe.param.billingportal.ConfigurationListParams;
import com.stripe.param.checkout.SessionCreateParams;
import dev.ikechi.launchkit.web.ApiProblemException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Stripe, in test mode only: this is a demo, so it won't start with a key that could move real money.
 * Prices and the customer page's settings are created in the Stripe account the first time they are needed.
 */
@Component
class StripePayments implements Payments {

	private static final Logger log = LoggerFactory.getLogger(StripePayments.class);

	/** A subscription in any other state gives no plan. */
	private static final Set<String> LIVE = Set.of("active", "trialing", "past_due");

	/** Marks what belongs to LaunchKit in an account that other projects may share. */
	private static final Map<String, String> OURS = Map.of("app", "launchkit");

	private final StripeClient stripe;

	private final Map<Plan, String> prices = new ConcurrentHashMap<>();

	private volatile String portalSettings;

	@Autowired
	StripePayments(@Value("${app.stripe.secret-key}") String key) {
		this(key, null);
	}

	/** @param address of a stand-in for Stripe, or null for the real one */
	StripePayments(String key, String address) {
		if (key.isBlank()) {
			this.stripe = null;
			log.info("No Stripe key, so plans can't be changed");
			return;
		}
		if (!key.startsWith("sk_test_") && !key.startsWith("rk_test_")) {
			throw new IllegalStateException("STRIPE_SECRET_KEY must be a test key (sk_test_... or rk_test_...). LaunchKit never takes real money.");
		}
		var client = StripeClient.builder().setApiKey(key).setConnectTimeout(5_000).setReadTimeout(15_000).setMaxNetworkRetries(1);
		if (address != null) {
			client.setApiBase(address);
		}
		this.stripe = client.build();
	}

	@Override
	public boolean ready() {
		return stripe != null;
	}

	@Override
	public String createCustomer(String workspace, String name, String email) {
		return ask(() -> stripe.v1().customers().create(CustomerCreateParams.builder().setName(name).setEmail(email)
			.putAllMetadata(OURS).putMetadata("workspace", workspace).build()).getId());
	}

	@Override
	public void deleteCustomer(String customer) {
		ask(() -> {
			try {
				return stripe.v1().customers().delete(customer);
			}
			catch (InvalidRequestException ex) {
				if ("resource_missing".equals(ex.getCode())) {
					return null; // deleted already, by an attempt that was cut short
				}
				throw ex;
			}
		});
	}

	@Override
	public Checkout openCheckout(String customer, Plan plan, String paidUrl, String cancelledUrl) {
		return ask(() -> {
			Session session = stripe.v1().checkout().sessions().create(SessionCreateParams.builder()
				.setMode(SessionCreateParams.Mode.SUBSCRIPTION)
				.setCustomer(customer)
				.addLineItem(SessionCreateParams.LineItem.builder().setPrice(price(plan)).setQuantity(1L).build())
				// Otherwise Stripe may charge in the visitor's currency, and the plan could not change later
				.setAdaptivePricing(SessionCreateParams.AdaptivePricing.builder().setEnabled(false).build())
				.setCustomText(SessionCreateParams.CustomText.builder()
					.setSubmit(SessionCreateParams.CustomText.Submit.builder()
						.setMessage("This is a demo. Pay with card 4242 4242 4242 4242, any future date and any code. No real money moves.")
						.build())
					.build())
				.setSuccessUrl(paidUrl)
				.setCancelUrl(cancelledUrl)
				.build());
			return new Checkout(session.getId(), session.getUrl());
		});
	}

	@Override
	public boolean closeCheckout(String checkout) {
		return ask(() -> {
			String status = stripe.v1().checkout().sessions().retrieve(checkout).getStatus();
			if ("open".equals(status)) {
				stripe.v1().checkout().sessions().expire(checkout);
			}
			return !"complete".equals(status);
		});
	}

	@Override
	public Optional<Subscription> subscription(String customer) {
		return ask(() -> stripe.v1().subscriptions().list(SubscriptionListParams.builder().setCustomer(customer)
			.setStatus(SubscriptionListParams.Status.ALL).setLimit(100L).build()).getData().stream()
			.filter(subscription -> LIVE.contains(subscription.getStatus())).findFirst().map(StripePayments::read));
	}

	@Override
	public void changePlan(Subscription from, Plan to) {
		boolean dearer = to.dollarsAMonth() > from.plan().dollarsAMonth();
		ask(() -> stripe.v1().subscriptions().update(from.id(), SubscriptionUpdateParams.builder()
			.addItem(SubscriptionUpdateParams.Item.builder().setId(from.item()).setPrice(price(to)).build())
			.setCancelAtPeriodEnd(false)
			.setProrationBehavior(dearer ? SubscriptionUpdateParams.ProrationBehavior.ALWAYS_INVOICE
					: SubscriptionUpdateParams.ProrationBehavior.CREATE_PRORATIONS)
			.setPaymentBehavior(SubscriptionUpdateParams.PaymentBehavior.ERROR_IF_INCOMPLETE)
			.build()));
	}

	@Override
	public void setEnding(Subscription subscription, boolean ending) {
		ask(() -> stripe.v1().subscriptions().update(subscription.id(),
				SubscriptionUpdateParams.builder().setCancelAtPeriodEnd(ending).build()));
	}

	@Override
	public String portal(String customer, String returnUrl) {
		return ask(() -> stripe.v1().billingPortal().sessions()
			.create(com.stripe.param.billingportal.SessionCreateParams.builder().setCustomer(customer)
				.setConfiguration(portalSettings()).setReturnUrl(returnUrl).build())
			.getUrl());
	}

	private static Subscription read(com.stripe.model.Subscription subscription) {
		SubscriptionItem item = subscription.getItems().getData().getFirst();
		return new Subscription(subscription.getId(), item.getId(), Plan.valueOf(item.getPrice().getMetadata().get("plan")),
				OffsetDateTime.ofInstant(Instant.ofEpochSecond(item.getCurrentPeriodEnd()), ZoneOffset.UTC),
				Boolean.TRUE.equals(subscription.getCancelAtPeriodEnd()) || subscription.getCancelAt() != null,
				"past_due".equals(subscription.getStatus()));
	}

	/** Found by name, and replaced by a new one if Plan.java says a different amount. */
	private String price(Plan plan) throws StripeException {
		String known = prices.get(plan);
		if (known != null) {
			return known;
		}
		String name = "launchkit_" + plan.name().toLowerCase() + "_monthly";
		long cents = plan.dollarsAMonth() * 100L;
		List<Price> found = stripe.v1().prices().list(PriceListParams.builder().addLookupKey(name).setActive(true).build()).getData();
		Price price = !found.isEmpty() && found.getFirst().getUnitAmount() == cents ? found.getFirst()
				: stripe.v1().prices().create(PriceCreateParams.builder().setCurrency("usd").setUnitAmount(cents)
					.setRecurring(PriceCreateParams.Recurring.builder().setInterval(PriceCreateParams.Recurring.Interval.MONTH).build())
					.setProductData(PriceCreateParams.ProductData.builder().setName("LaunchKit " + plan.label()).putAllMetadata(OURS).build())
					.setLookupKey(name).setTransferLookupKey(true).putAllMetadata(OURS).putMetadata("plan", plan.name())
					.build());
		prices.put(plan, price.getId());
		return price.getId();
	}

	/** Invoices and the card only. Plans are changed in LaunchKit, which explains what happens to the limits. */
	private String portalSettings() throws StripeException {
		if (portalSettings == null) {
			var found = stripe.v1().billingPortal().configurations()
				.list(ConfigurationListParams.builder().setActive(true).setLimit(100L).build()).getData().stream()
				.filter(c -> c.getMetadata() != null && OURS.get("app").equals(c.getMetadata().get("app"))).findFirst();
			portalSettings = found.isPresent() ? found.get().getId() : stripe.v1().billingPortal().configurations()
				.create(ConfigurationCreateParams.builder().putAllMetadata(OURS)
					.setFeatures(ConfigurationCreateParams.Features.builder()
						.setInvoiceHistory(ConfigurationCreateParams.Features.InvoiceHistory.builder().setEnabled(true).build())
						.setPaymentMethodUpdate(ConfigurationCreateParams.Features.PaymentMethodUpdate.builder().setEnabled(true).build())
						.build())
					.build()).getId();
		}
		return portalSettings;
	}

	private interface Question<T> {

		T ask() throws StripeException;

	}

	private static <T> T ask(Question<T> question) {
		try {
			return question.ask();
		}
		catch (CardException ex) {
			throw new ApiProblemException(HttpStatus.PAYMENT_REQUIRED, "Payment failed",
					"The card was not charged, so the plan stays as it was. Check the card under Invoices and card, then try again.");
		}
		catch (StripeException ex) {
			log.error("Stripe refused or didn't answer (request {})", ex.getRequestId(), ex);
			throw new ApiProblemException(HttpStatus.BAD_GATEWAY, "Payments unavailable",
					"The payment service didn't answer. Try again in a minute.");
		}
	}

}
