package dev.ikechi.launchkit.mail;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param enabled   nothing is sent unless this is true
 * @param from      the sender, an address Mailjet has verified
 * @param onlyTo    if not empty, nobody else is sent anything
 * @param mostADay  for the whole application, to stay inside Mailjet's allowance
 */
@ConfigurationProperties("app.mail")
public record MailProperties(@DefaultValue("false") boolean enabled, @DefaultValue("") String from, List<String> onlyTo,
		@DefaultValue("100") int mostADay) {

	public MailProperties {
		from = unquoted(from);
		onlyTo = onlyTo == null ? List.of() : onlyTo.stream().map(MailProperties::unquoted).filter(to -> !to.isEmpty()).toList();
	}

	/** Docker drops the quotes around a value in an .env file, but Spring keeps them. */
	private static String unquoted(String value) {
		return value.strip().replaceAll("^['\"]|['\"]$", "").strip();
	}

}
