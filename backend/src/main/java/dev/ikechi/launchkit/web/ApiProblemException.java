package dev.ikechi.launchkit.web;

import java.util.Map;

import org.springframework.http.HttpStatus;

/** An error that maps straight to an RFC 7807 problem with the given status, title and detail. */
public class ApiProblemException extends RuntimeException {

	private final HttpStatus status;

	private final String title;

	private final Map<String, String> errors;

	public ApiProblemException(HttpStatus status, String title, String detail) {
		this(status, title, detail, Map.of());
	}

	/** With an {@code errors} map of field name to message, like a validation failure. */
	public ApiProblemException(HttpStatus status, String title, String detail, Map<String, String> errors) {
		super(detail);
		this.status = status;
		this.title = title;
		this.errors = Map.copyOf(errors);
	}

	public Map<String, String> errors() {
		return errors;
	}

	public HttpStatus status() {
		return status;
	}

	public String title() {
		return title;
	}

}
