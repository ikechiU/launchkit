package dev.ikechi.launchkit.plan;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import dev.ikechi.launchkit.activity.Activity;
import dev.ikechi.launchkit.activity.Activity.Action;
import dev.ikechi.launchkit.auth.AuthService;
import dev.ikechi.launchkit.plan.Payments.Checkout;
import dev.ikechi.launchkit.plan.Payments.Subscription;
import dev.ikechi.launchkit.web.ApiProblemException;
import dev.ikechi.launchkit.workspace.Role;
import dev.ikechi.launchkit.workspace.WorkspaceAccess;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps a workspace's plan the same as its subscription at Stripe.
 *
 * <p>Nothing is ever read from a message Stripe sends, apart from whose it is. {@link #copy} locks the
 * workspace and then asks Stripe what is true now, so messages may come late, twice or in the wrong order.
 */
@Service
public class Billing {

	private final JdbcClient db;

	private final WorkspaceAccess access;

	private final Activity activity;

	private final Plans plans;

	private final Payments payments;

	private final AuthService auth;

	private final String publicUrl;

	Billing(JdbcClient db, WorkspaceAccess access, Activity activity, Plans plans, Payments payments, AuthService auth,
			@Value("${app.public-url}") String publicUrl) {
		this.db = db;
		this.access = access;
		this.activity = activity;
		this.plans = plans;
		this.payments = payments;
		this.auth = auth;
		this.publicUrl = publicUrl;
	}

	private record Account(String customerId, String subscriptionId, boolean ending, String checkoutId, Long checkoutBy) {
	}

	/** @return where to pay, or empty if the change is already done */
	@Transactional
	public Optional<String> change(long userId, UUID workspace, Plan to) {
		enter(userId, workspace);
		Optional<Account> account = account(workspace);
		Optional<Subscription> now = account.flatMap(a -> copy(workspace, a, userId));
		if (now.isEmpty() && to != Plan.FREE) {
			// A page opened earlier must not be payable next to the new one, or the workspace could pay twice
			String open = account.map(Account::checkoutId).orElse(null);
			if (open == null || payments.closeCheckout(open)) {
				return Optional.of(checkout(userId, workspace, account.map(Account::customerId).orElse(null), to));
			}
			now = copy(workspace, account.get(), userId);
			if (now.isEmpty()) { // paid and ended since
				return Optional.of(checkout(userId, workspace, account.get().customerId(), to));
			}
		}
		if (now.isPresent()) {
			apply(now.get(), to);
			copy(workspace, account.get(), userId);
		}
		return Optional.empty();
	}

	private void apply(Subscription now, Plan to) {
		if (to == Plan.FREE) {
			payments.setEnding(now, true);
		}
		else if (now.pastDue()) {
			throw new ApiProblemException(HttpStatus.CONFLICT, "Payment due",
					"The last payment failed. Update the card under Invoices and card first.");
		}
		else if (to != now.plan()) {
			payments.changePlan(now, to);
		}
		else if (now.ending()) {
			payments.setEnding(now, false);
		}
	}

	private String checkout(long userId, UUID workspace, String customer, Plan to) {
		if (customer == null) {
			String name = db.sql("SELECT name FROM workspaces WHERE id = :id").param("id", workspace).query(String.class).single();
			customer = payments.createCustomer(workspace.toString(), name, auth.signedIn(userId).email());
			db.sql("INSERT INTO billing (workspace_id, customer_id) VALUES (:workspace, :customer)").param("workspace", workspace)
				.param("customer", customer).update();
		}
		Checkout checkout = payments.openCheckout(customer, to, page(workspace) + "?paid", page(workspace));
		db.sql("UPDATE billing SET checkout_id = :checkout, checkout_by = :user WHERE workspace_id = :workspace")
			.param("checkout", checkout.id()).param("user", userId).param("workspace", workspace).update();
		return checkout.url();
	}

	/** For the way back from Stripe's page, which can be quicker than Stripe's message. */
	@Transactional
	public void refresh(long userId, UUID workspace) {
		enter(userId, workspace);
		account(workspace).ifPresent(account -> copy(workspace, account, account.checkoutBy()));
	}

	/** @return a page with the invoices and the card */
	@Transactional(readOnly = true)
	public String portal(long userId, UUID workspace) {
		access.enter(userId, workspace, Role.OWNER);
		requireReady();
		Account account = account(workspace).orElseThrow(() -> new ApiProblemException(HttpStatus.NOT_FOUND, "No invoices yet",
				"This workspace has never paid for a plan."));
		return payments.portal(account.customerId(), page(workspace));
	}

	/** Something changed for this customer. Someone else's customer is ignored: the Stripe account may be shared. */
	@Transactional
	public void changedAtStripe(String customer) {
		requireReady();
		access.nameCustomer(customer);
		Optional<UUID> workspace = db.sql("SELECT workspace_id FROM billing WHERE customer_id = :customer")
			.param("customer", customer).query(UUID.class).optional();
		if (workspace.isEmpty()) {
			return;
		}
		access.open(workspace.get());
		access.lock(workspace.get());
		account(workspace.get()).ifPresent(account -> copy(workspace.get(), account, account.checkoutBy()));
	}

	/** Before a workspace is deleted, so that nobody goes on paying for it. Called with it locked. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void close(UUID workspace) {
		account(workspace).ifPresent(account -> {
			requireReady();
			if (account.checkoutId() != null) {
				payments.closeCheckout(account.checkoutId());
			}
			payments.deleteCustomer(account.customerId());
		});
	}

	/**
	 * Copies what is true at Stripe, with the workspace locked.
	 * @param by who to name in the log, or null for Stripe itself
	 */
	private Optional<Subscription> copy(UUID workspace, Account before, Long by) {
		Optional<Subscription> now = payments.subscription(before.customerId());
		Account last = account(workspace).orElse(before);
		db.sql("""
				UPDATE billing SET subscription_id = :subscription, renews_at = :renews, ending = :ending, past_due = :pastDue,
				checkout_id = CASE WHEN :paid THEN NULL ELSE checkout_id END,
				checkout_by = CASE WHEN :paid THEN NULL ELSE checkout_by END
				WHERE workspace_id = :workspace""")
			.param("subscription", now.map(Subscription::id).orElse(null))
			.param("renews", now.map(Subscription::renewsAt).orElse(null), java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
			.param("ending", now.map(Subscription::ending).orElse(false))
			.param("pastDue", now.map(Subscription::pastDue).orElse(false)).param("paid", now.isPresent())
			.param("workspace", workspace).update();
		Plan plan = now.map(Subscription::plan).orElse(Plan.FREE);
		if (plans.set(workspace, plan)) {
			activity.add(workspace, by, Action.PLAN_CHANGED, plan.label(), null);
		}
		boolean ending = now.map(Subscription::ending).orElse(false);
		if (now.isPresent() && ending != last.ending()) {
			activity.add(workspace, by, ending ? Action.PLAN_CANCELLED : Action.PLAN_KEPT, plan.label(), null);
		}
		return now;
	}

	private void enter(long userId, UUID workspace) {
		access.enterAlone(userId, workspace, Role.OWNER);
		requireReady();
	}

	private void requireReady() {
		if (!payments.ready()) {
			throw new ApiProblemException(HttpStatus.SERVICE_UNAVAILABLE, "Payments not set up", "Payments aren't connected here, so the plan can't change.");
		}
	}

	private Optional<Account> account(UUID workspace) {
		return db.sql("SELECT customer_id, subscription_id, ending, checkout_id, checkout_by FROM billing WHERE workspace_id = :workspace")
			.param("workspace", workspace).query(Account.class).optional();
	}

	private String page(UUID workspace) {
		return publicUrl + "/app/w/" + workspace + "/plan";
	}

}
