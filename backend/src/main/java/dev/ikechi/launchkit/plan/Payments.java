package dev.ikechi.launchkit.plan;

import java.time.OffsetDateTime;
import java.util.Optional;

/** What LaunchKit needs from a payment company. Tests use one that lives in memory. */
interface Payments {

	/** False until the keys are set. Nothing else may be called then. */
	boolean ready();

	/** @return the new customer's id */
	String createCustomer(String workspace, String name, String email);

	/** Deletes the customer and ends their subscription at once. */
	void deleteCustomer(String customer);

	/** Opens a page where the customer can pay for a plan. */
	Checkout openCheckout(String customer, Plan plan, String paidUrl, String cancelledUrl);

	/** Makes sure nobody can pay on this page any more. @return false if someone already has */
	boolean closeCheckout(String checkout);

	/** The subscription the customer has right now, asked for fresh every time. */
	Optional<Subscription> subscription(String customer);

	/** Moves to another paid plan now. A dearer one charges the difference first, and doesn't change if that fails. */
	void changePlan(Subscription from, Plan to);

	/** Ends the subscription when the paid month is over, or takes that back. */
	void setEnding(Subscription subscription, boolean ending);

	/** A page with the customer's invoices and card. */
	String portal(String customer, String returnUrl);

	record Checkout(String id, String url) {
	}

	/**
	 * @param item the line that carries the price
	 * @param renewsAt when the paid month is over
	 * @param ending it won't renew
	 * @param pastDue the last payment failed and is being tried again
	 */
	record Subscription(String id, String item, Plan plan, OffsetDateTime renewsAt, boolean ending, boolean pastDue) {
	}

}
