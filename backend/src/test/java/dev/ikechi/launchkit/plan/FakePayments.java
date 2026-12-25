package dev.ikechi.launchkit.plan;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import dev.ikechi.launchkit.web.ApiProblemException;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;

/** A payment company in memory. Tests press its buttons as the customer or the bank would. */
@TestComponent
@Primary
public class FakePayments implements Payments {

	private record Page(String customer, Plan plan, String status) {
	}

	private final Map<String, Subscription> subscriptions = new ConcurrentHashMap<>();

	private final Map<String, Page> pages = new ConcurrentHashMap<>();

	private final Map<String, String> customers = new ConcurrentHashMap<>();

	final AtomicInteger charges = new AtomicInteger();

	volatile boolean cardDeclined;

	/** Deleting a customer fails. */
	public volatile boolean down;

	/** The customer pays. @return false if the page is closed */
	public boolean pay(String url) {
		String id = url.substring(url.lastIndexOf('/') + 1);
		Page page = pages.get(id);
		if (!page.status().equals("open")) {
			return false;
		}
		pages.put(id, new Page(page.customer(), page.plan(), "complete"));
		charges.incrementAndGet();
		put(page.customer(), page.plan(), false, false);
		return true;
	}

	/** Changes made at Stripe itself: a renewal that failed, a cancelled subscription. */
	void put(String customer, Plan plan, boolean ending, boolean pastDue) {
		subscriptions.put(customer, new Subscription("sub_" + customer, "si_1", plan, OffsetDateTime.now().plusMonths(1), ending, pastDue));
	}

	void end(String customer) {
		subscriptions.remove(customer);
	}

	public String customerOf(String workspace) {
		return customers.get(workspace);
	}

	public boolean isCustomer(String customer) {
		return customers.containsValue(customer);
	}

	@Override
	public boolean ready() {
		return true;
	}

	@Override
	public String createCustomer(String workspace, String name, String email) {
		String id = "cus_" + UUID.randomUUID();
		customers.put(workspace, id);
		return id;
	}

	@Override
	public void deleteCustomer(String customer) {
		if (down) {
			throw new ApiProblemException(HttpStatus.BAD_GATEWAY, "Payments unavailable", "Down");
		}
		subscriptions.remove(customer);
		customers.values().remove(customer);
	}

	@Override
	public Checkout openCheckout(String customer, Plan plan, String paidUrl, String cancelledUrl) {
		String id = "cs_" + UUID.randomUUID();
		pages.put(id, new Page(customer, plan, "open"));
		return new Checkout(id, "https://pay.example.org/" + id);
	}

	@Override
	public boolean closeCheckout(String checkout) {
		Page page = pages.get(checkout);
		if (page.status().equals("complete")) {
			return false;
		}
		pages.put(checkout, new Page(page.customer(), page.plan(), "expired"));
		return true;
	}

	@Override
	public Optional<Subscription> subscription(String customer) {
		return Optional.ofNullable(subscriptions.get(customer));
	}

	@Override
	public void changePlan(Subscription from, Plan to) {
		if (cardDeclined) {
			throw new ApiProblemException(HttpStatus.PAYMENT_REQUIRED, "Payment failed", "Declined");
		}
		put(from.id().substring("sub_".length()), to, false, false);
	}

	@Override
	public void setEnding(Subscription subscription, boolean ending) {
		put(subscription.id().substring("sub_".length()), subscription.plan(), ending, subscription.pastDue());
	}

	@Override
	public String portal(String customer, String returnUrl) {
		return "https://pay.example.org/portal/" + customer;
	}

}
