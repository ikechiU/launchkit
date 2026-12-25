package dev.ikechi.launchkit.web;

import jakarta.servlet.http.HttpServletRequest;

/**
 * The client IP. Host Nginx overwrites X-Real-IP with the visitor's address (after Cloudflare's
 * real-IP handling), so it is the only header trusted. CF-Connecting-IP is never read.
 */
public final class ClientIp {

	public static final String HEADER = "X-Real-IP";

	private ClientIp() {
	}

	public static String of(HttpServletRequest request) {
		String header = request.getHeader(HEADER);
		return (header != null && !header.isBlank()) ? header.trim() : request.getRemoteAddr();
	}

}
