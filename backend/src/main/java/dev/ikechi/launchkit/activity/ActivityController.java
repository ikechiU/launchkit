package dev.ikechi.launchkit.activity;

import java.util.List;
import java.util.UUID;

import dev.ikechi.launchkit.activity.Activity.Entry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Workspaces")
class ActivityController {

	private final Activity activity;

	ActivityController(Activity activity) {
		this.activity = activity;
	}

	@GetMapping("/api/v1/workspaces/{workspace}/activity")
	@Operation(summary = "Who did what, newest first, 50 at a time (admins and owners)")
	List<Entry> list(Authentication user, @PathVariable UUID workspace, @RequestParam(required = false) Long before) {
		return activity.list(Long.parseLong(user.getName()), workspace, before);
	}

}
