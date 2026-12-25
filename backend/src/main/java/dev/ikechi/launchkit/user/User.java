package dev.ikechi.launchkit.user;

import java.util.Locale;
import java.util.UUID;

/**
 * @param passwordHash BCrypt, or null for someone who cannot sign in with a password
 * @param demoId the demo this made-up person belongs to, or null for a real account
 */
public record User(long id, String email, String passwordHash, String fullName, UUID demoId) {

	public static String normalizeEmail(String email) {
		return email.trim().toLowerCase(Locale.ROOT);
	}

}
