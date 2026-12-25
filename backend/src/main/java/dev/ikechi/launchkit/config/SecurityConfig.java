package dev.ikechi.launchkit.config;

import dev.ikechi.launchkit.auth.UserJwtAuthenticationConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

/**
 * API security. Stateless: no sessions, no form login. Requests authenticate with a short-lived
 * JWT access token in the Authorization header; the refresh token travels only in an HttpOnly
 * cookie scoped to /api/v1/auth. Public: health, API docs and sign-in.
 * Who may do what inside a workspace is decided by WorkspaceAccess, not here.
 */
@Configuration
public class SecurityConfig {

	@Bean
	SecurityFilterChain apiSecurity(HttpSecurity http, UserJwtAuthenticationConverter jwtConverter) throws Exception {
		http
			.csrf(csrf -> csrf.disable())
			.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.httpBasic(basic -> basic.disable())
			.formLogin(form -> form.disable())
			.exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
			.authorizeHttpRequests(auth -> auth
				.requestMatchers("/api/health", "/api/health/**").permitAll()
				.requestMatchers("/api/docs", "/api/docs/**", "/api/swagger-ui/**").permitAll()
				.requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login",
						"/api/v1/auth/refresh", "/api/v1/auth/logout",
						"/api/v1/auth/confirm", "/api/v1/auth/forgot", "/api/v1/auth/reset", "/api/v1/auth/invited",
						"/api/v1/auth/demo", "/api/v1/auth/demo/join", "/api/v1/auth/demo/people/*").permitAll()
				// The token from the invite's link is the credential.
				.requestMatchers(HttpMethod.POST, "/api/v1/invites/preview").permitAll()
				// Signed by Stripe; StripeController checks it.
				.requestMatchers(HttpMethod.POST, "/api/v1/stripe/webhook").permitAll()
				// Lets error responses keep their real status instead of becoming 401.
				.requestMatchers("/error").permitAll()
				.anyRequest().authenticated())
			// Access tokens: Authorization: Bearer <JWT>, HS256, 15 minutes.
			.oauth2ResourceServer(oauth -> oauth
				.bearerTokenResolver(bearerTokenResolver())
				.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtConverter)));
		return http.build();
	}

	/**
	 * Ignores the Authorization header on sign-in endpoints, so a stale or expired access token
	 * cannot block a refresh or a new login.
	 */
	static BearerTokenResolver bearerTokenResolver() {
		DefaultBearerTokenResolver standard = new DefaultBearerTokenResolver();
		return request -> {
			String path = request.getRequestURI();
			if (path.startsWith("/api/v1/auth/")) {
				return null;
			}
			return standard.resolve(request);
		};
	}

}
