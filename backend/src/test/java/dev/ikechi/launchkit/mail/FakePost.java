package dev.ikechi.launchkit.mail;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/** A mailbox for everyone. Nothing leaves the tests. */
@Primary
@Component
public class FakePost implements Post {

	private final List<Letter> letters = new CopyOnWriteArrayList<>();

	public volatile boolean ready = true;

	@Override
	public boolean ready() {
		return ready;
	}

	@Override
	public void deliver(Letter letter) {
		letters.add(letter);
	}

	/** Oldest first. */
	public List<Letter> to(String email) {
		return letters.stream().filter(letter -> letter.to().equals(email)).toList();
	}

	public Letter newest() {
		return letters.getLast();
	}

	/** What comes after the # in the newest link. */
	public String newestToken() {
		return token(newest());
	}

	public static String token(Letter letter) {
		return letter.link().substring(letter.link().indexOf('#') + 1);
	}

}
