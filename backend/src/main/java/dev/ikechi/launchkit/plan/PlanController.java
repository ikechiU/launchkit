package dev.ikechi.launchkit.plan;

import java.util.UUID;

import dev.ikechi.launchkit.plan.Plans.Usage;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/workspaces/{workspace}/plan")
@Tag(name = "Plans")
class PlanController {

	private final Plans plans;

	private final Billing billing;

	PlanController(Plans plans, Billing billing) {
		this.plans = plans;
		this.billing = billing;
	}

	record PlanRequest(@NotNull Plan plan) {
	}

	/** @param url a page at Stripe to go to, or null if there is nothing left to do */
	record Next(String url) {
	}

	@GetMapping
	@Operation(summary = "The workspace's plan, what it uses, and the plans on offer")
	Usage usage(Authentication user, @PathVariable UUID workspace) {
		return plans.usage(id(user), workspace);
	}

	@PostMapping
	@Operation(summary = "Change the plan (owners)", description = "The first paid plan answers with a page to pay on. "
			+ "Later changes happen at once, and going back to Free happens when the paid month is over.")
	Next change(Authentication user, @PathVariable UUID workspace, @Valid @RequestBody PlanRequest request) {
		return new Next(billing.change(id(user), workspace, request.plan()).orElse(null));
	}

	@PostMapping("/refresh")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Operation(summary = "Ask Stripe for the current state (owners)")
	void refresh(Authentication user, @PathVariable UUID workspace) {
		billing.refresh(id(user), workspace);
	}

	@PostMapping("/portal")
	@Operation(summary = "A page with the invoices and the card (owners)")
	Next portal(Authentication user, @PathVariable UUID workspace) {
		return new Next(billing.portal(id(user), workspace));
	}

	private static long id(Authentication user) {
		return Long.parseLong(user.getName());
	}

}
