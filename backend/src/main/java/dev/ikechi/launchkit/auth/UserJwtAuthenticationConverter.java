package dev.ikechi.launchkit.auth;

import java.util.List;

import dev.ikechi.launchkit.user.Users;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Turns a verified access token into an authentication named after the user id. A token whose user has
 * been deleted since is rejected with 401.
 */
@Component
public class UserJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

	public static final String USER_GONE = "user no longer exists";

	private final Users users;

	public UserJwtAuthenticationConverter(Users users) {
		this.users = users;
	}

	@Override
	public AbstractAuthenticationToken convert(Jwt jwt) {
		long userId;
		try {
			userId = Long.parseLong(jwt.getSubject());
		}
		catch (NumberFormatException ex) {
			throw new InvalidBearerTokenException("malformed subject");
		}
		if (!users.exists(userId)) {
			throw new InvalidBearerTokenException(USER_GONE);
		}
		return new JwtAuthenticationToken(jwt, List.of(), jwt.getSubject());
	}

}
