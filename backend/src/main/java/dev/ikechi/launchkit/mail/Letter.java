package dev.ikechi.launchkit.mail;

/** @param link where it leads, on a line of its own under the text */
public record Letter(String to, String subject, String text, String link) {
}
