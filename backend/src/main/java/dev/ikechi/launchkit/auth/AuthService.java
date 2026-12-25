package dev.ikechi.launchkit.auth;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.UUID;

import dev.ikechi.launchkit.auth.EmailLinks.Kind;
import dev.ikechi.launchkit.mail.Letter;
import dev.ikechi.launchkit.mail.Mail;
import dev.ikechi.launchkit.auth.AccessTokenService.IssuedAccessToken;
import dev.ikechi.launchkit.auth.AuthDtos.RegisterRequest;
import dev.ikechi.launchkit.user.User;
import dev.ikechi.launchkit.user.Users;
import dev.ikechi.launchkit.web.ApiProblemException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

	static final long MIN_FORM_MILLIS = 2_000;

	private final Users users;

	private final PasswordEncoder passwords;

	private final AccessTokenService accessTokens;

	private final RefreshTokens refreshTokens;

	private final EmailLinks links;

	private final Mail mail;

	private final Clock clock;

	private final String publicUrl;

	/** Compared against when the email is unknown, so a miss takes as long as a wrong password. */
	private final String timingDummyHash;

	AuthService(Users users, PasswordEncoder passwords, AccessTokenService accessTokens, RefreshTokens refreshTokens,
			EmailLinks links, Mail mail, Clock clock, @Value("${app.public-url}") String publicUrl) {
		this.users = users;
		this.passwords = passwords;
		this.accessTokens = accessTokens;
		this.refreshTokens = refreshTokens;
		this.links = links;
		this.mail = mail;
		this.clock = clock;
		this.publicUrl = publicUrl;
		this.timingDummyHash = passwords.encode("timing-dummy-password");
	}

	/**
	 * Emails a link to continue with. The answer is the same whether or not the address has an account, so
	 * nobody can find out who has one. Bots that fill the honeypot or submit in under 2 seconds are turned away.
	 */
	@Transactional
	public void register(RegisterRequest request) {
		boolean honeypotFilled = request.website() != null && !request.website().isBlank();
		boolean tooFast = request.formElapsedMs() == null || request.formElapsedMs() < MIN_FORM_MILLIS;
		if (honeypotFilled || tooFast) {
			throw new ApiProblemException(HttpStatus.BAD_REQUEST, "Sign-up rejected",
					"Sign-up could not be completed. Please try again.");
		}
		String email = User.normalizeEmail(request.email());
		if (users.byEmail(email).isPresent()) {
			mail.send(new Letter(email, "You already have a LaunchKit account",
					"Someone, probably you, tried to sign up with this address. It already has an account, so sign in instead. "
							+ "If you forgot the password, you can choose a new one there.",
					publicUrl + "/login"), null);
			return;
		}
		sendLink(Kind.SIGN_UP, email, "Finish signing up to LaunchKit",
				"Open this link to choose a password and finish signing up. It works once, for 24 hours. "
						+ "If you didn't ask for this, ignore it and no account is made.",
				"/confirm#");
	}

	/** The end of a sign-up. Only now is there an account, made by someone who can read the address. */
	@Transactional
	public Session confirm(String token, String fullName, String password) {
		return createAccount(links.use(Kind.SIGN_UP, token).orElseThrow(AuthService::deadLink), fullName, password);
	}

	/** Only for an address that was just proven to be theirs. */
	@Transactional
	public Session createAccount(String email, String fullName, String password) {
		try {
			return startSession(users.add(email, passwords.encode(password), fullName.trim()));
		}
		catch (DuplicateKeyException taken) {
			throw new ApiProblemException(HttpStatus.CONFLICT, "Email already registered",
					"This address already has an account. Sign in instead.");
		}
	}

	/** Emails a link to choose a new password, if there is such an account. The answer doesn't say. */
	@Transactional
	public void forgot(String address) {
		users.byEmail(address).ifPresent(user -> sendLink(Kind.RESET, user.email(), "Choose a new LaunchKit password",
				"Open this link to choose a new password. It works once, for an hour. If you didn't ask for this, ignore it "
						+ "and your password stays the same.",
				"/reset#"));
	}

	/** Also signs them out everywhere else, in case someone else knew the old password. */
	@Transactional
	public Session reset(String token, String password) {
		User user = links.use(Kind.RESET, token).flatMap(users::byEmail).orElseThrow(AuthService::deadLink);
		users.setPassword(user.id(), passwords.encode(password));
		refreshTokens.revokeAll(user.id());
		return startSession(user);
	}

	private void sendLink(Kind kind, String email, String subject, String text, String path) {
		String token = Secrets.create();
		// The token comes after a #, so it never reaches a server's log. If nothing is sent, the last link keeps working.
		if (mail.send(new Letter(email, subject, text, publicUrl + path + token), null)) {
			links.keep(kind, email, token);
		}
	}

	private static ApiProblemException deadLink() {
		return new ApiProblemException(HttpStatus.GONE, "Link expired", "This link was already used, replaced by a newer one, or has expired. Ask for a new one.");
	}

	@Transactional
	public Session login(String email, String password) {
		User user = users.byEmail(email).orElse(null);
		boolean canSignIn = user != null && user.passwordHash() != null;
		boolean matches = passwords.matches(password, canSignIn ? user.passwordHash() : timingDummyHash);
		if (!canSignIn || !matches) {
			throw new ApiProblemException(HttpStatus.UNAUTHORIZED, "Sign-in failed", "Email or password is incorrect.");
		}
		return startSession(user);
	}

	/** The account behind a valid token. 401 when it has been deleted since. */
	public User signedIn(long userId) {
		return users.byId(userId)
			.orElseThrow(() -> new ApiProblemException(HttpStatus.UNAUTHORIZED, "Not signed in", "User no longer exists."));
	}

	@Transactional(noRollbackFor = RefreshTokens.InvalidRefreshTokenException.class)
	public Session refresh(String refreshToken) {
		RefreshTokens.Rotation rotation = refreshTokens.rotate(refreshToken);
		User user = signedIn(rotation.userId());
		seen(user);
		return new Session(user, accessTokens.issue(user), rotation.refreshToken());
	}

	@Transactional
	public void logout(String refreshToken) {
		refreshTokens.revokeFamilyOf(refreshToken);
	}

	/** For someone the application itself just made. */
	@Transactional
	public Session sessionFor(User user) {
		return startSession(user);
	}

	/** Ends this session and starts one as another person in the same demo. If that isn't allowed, nothing changes. */
	@Transactional
	public Session switchInDemo(String refreshToken, long to) {
		RefreshTokens.Rotation current;
		try {
			current = refreshTokens.rotate(refreshToken);
		}
		catch (RefreshTokens.InvalidRefreshTokenException ex) {
			throw new ApiProblemException(HttpStatus.UNAUTHORIZED, "Not signed in", "Session expired. Please sign in again.");
		}
		UUID demo = signedIn(current.userId()).demoId();
		User other = users.byId(to).filter(user -> demo != null && demo.equals(user.demoId()))
			.orElseThrow(() -> new ApiProblemException(HttpStatus.NOT_FOUND, "Not found", "There is no such person in this demo."));
		refreshTokens.revokeFamilyOf(current.refreshToken());
		return startSession(other);
	}

	private void seen(User user) {
		users.seen(user.id(), clock.instant().atOffset(ZoneOffset.UTC));
	}

	private Session startSession(User user) {
		seen(user);
		return new Session(user, accessTokens.issue(user), refreshTokens.startFamily(user.id()));
	}

	public record Session(User user, IssuedAccessToken accessToken, String refreshToken) {
	}

}
