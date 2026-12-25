package dev.ikechi.launchkit.mail;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

class MailPropertiesTests {

	@Test
	void quotesFromAnEnvFileAreIgnored() {
		// Spring splits the list first, so only its ends have quotes
		MailProperties quoted = new MailProperties(true, "'LaunchKit <a@example.org>'", List.of("'b@example.org", "c@example.org'"), 100);
		assertEquals("LaunchKit <a@example.org>", quoted.from());
		assertEquals(List.of("b@example.org", "c@example.org"), quoted.onlyTo());
		assertEquals(List.of(), new MailProperties(false, "", null, 100).onlyTo());
		assertEquals(List.of(), new MailProperties(false, "", List.of("''"), 100).onlyTo());
	}

}
