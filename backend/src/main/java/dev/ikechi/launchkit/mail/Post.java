package dev.ikechi.launchkit.mail;

/** Carries letters. The only place that talks to a mail server. */
public interface Post {

	/** False if letters would silently go nowhere. */
	boolean ready();

	/** Returns at once; a slow mail server holds nobody up. */
	void deliver(Letter letter);

}
