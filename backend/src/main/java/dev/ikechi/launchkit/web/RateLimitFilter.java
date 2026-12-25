package dev.ikechi.launchkit.web;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

/**
 * Per-client rate limits (Bucket4j, keyed on X-Real-IP). Each rule has its own bucket per IP. A
 * {@code *} in a rule's path matches one path segment.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

	/** A limit of {@code capacity} requests per {@code period} for one method and path. */
	public record Rule(String name, String method, String path, int capacity, Duration period) {

		boolean matches(String requestPath) {
			if (!path.contains("*")) {
				return path.equals(requestPath);
			}
			return requestPath.matches(java.util.regex.Pattern.quote(path).replace("*", "\\E[^/]+\\Q"));
		}

	}

	static final List<Rule> RULES = List.of(
			new Rule("login", "POST", "/api/v1/auth/login", 10, Duration.ofMinutes(1)),
			new Rule("register", "POST", "/api/v1/auth/register", 5, Duration.ofHours(1)),
			new Rule("confirm", "POST", "/api/v1/auth/confirm", 20, Duration.ofHours(1)),
			new Rule("forgot", "POST", "/api/v1/auth/forgot", 5, Duration.ofHours(1)),
			new Rule("reset", "POST", "/api/v1/auth/reset", 20, Duration.ofHours(1)),
			new Rule("invited", "POST", "/api/v1/auth/invited", 20, Duration.ofHours(1)),
			new Rule("delete-account", "POST", "/api/v1/me/delete", 10, Duration.ofHours(1)),
			new Rule("demo-join", "POST", "/api/v1/auth/demo/join", 30, Duration.ofHours(1)),
			new Rule("demo", "POST", "/api/v1/auth/demo", 10, Duration.ofHours(1)),
			new Rule("demo-person", "POST", "/api/v1/auth/demo/people/*", 60, Duration.ofMinutes(1)),
			new Rule("new-workspace", "POST", "/api/v1/workspaces", 20, Duration.ofHours(1)),
			new Rule("invite", "POST", "/api/v1/workspaces/*/invites", 30, Duration.ofHours(1)),
			new Rule("invite-link", "POST", "/api/v1/invites/*", 20, Duration.ofMinutes(1)),
			new Rule("plan", "POST", "/api/v1/workspaces/*/plan", 30, Duration.ofHours(1)),
			new Rule("plan-pages", "POST", "/api/v1/workspaces/*/plan/*", 60, Duration.ofHours(1)));

	private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
		.expireAfterAccess(Duration.ofHours(1))
		.maximumSize(100_000)
		.build();

	private final JsonMapper json = JsonMapper.builder().build();

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Rule rule = match(request);
		if (rule == null) {
			chain.doFilter(request, response);
			return;
		}
		Bucket bucket = buckets.get(rule.name() + "|" + ClientIp.of(request), key -> newBucket(rule));
		ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
		response.setHeader("X-RateLimit-Limit", String.valueOf(rule.capacity()));
		response.setHeader("X-RateLimit-Remaining", String.valueOf(probe.getRemainingTokens()));
		if (probe.isConsumed()) {
			chain.doFilter(request, response);
			return;
		}
		long retryAfter = Math.max(1, TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill()) + 1);
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS,
				"Too many requests. Try again in " + retryAfter + " seconds.");
		problem.setTitle("Rate limit exceeded");
		response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
		response.setHeader("Retry-After", String.valueOf(retryAfter));
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		json.writeValue(response.getOutputStream(), problem);
	}

	private static Rule match(HttpServletRequest request) {
		String path = request.getRequestURI();
		for (Rule rule : RULES) {
			if (rule.method().equalsIgnoreCase(request.getMethod()) && rule.matches(path)) {
				return rule;
			}
		}
		return null;
	}

	private static Bucket newBucket(Rule rule) {
		return Bucket.builder()
			.addLimit(Bandwidth.builder().capacity(rule.capacity()).refillGreedy(rule.capacity(), rule.period()).build())
			.build();
	}

}
