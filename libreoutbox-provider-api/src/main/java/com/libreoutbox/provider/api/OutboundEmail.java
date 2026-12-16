// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * One email to submit to a provider. Header values are checked for line breaks so a variable can
 * never inject extra headers. {@link #toString()} omits the subject and bodies because email
 * content must never reach logs.
 *
 * <p>The {@code internalLink} callback supplies runtime behavior. Equality, hashing and string
 * output exclude it.
 *
 * @param reference LibreOutbox's identifier of the message; providers that can echo a value back in
 *     their feedback (for example as a custom header) should do so, so events can be correlated
 * @param fromEmail the sender address
 * @param fromName the sender display name, or {@code null}
 * @param replyTo the reply-to address, or {@code null}
 * @param to the recipient address
 * @param subject the subject (single line)
 * @param html the HTML body
 * @param text the plain-text body, or {@code null}
 * @param trackOpens whether the provider should add an open pixel
 * @param trackClicks whether the provider should rewrite links
 * @param internalLink identifies workspace links excluded from click tracking
 * @param headers extra headers such as {@code Message-ID}, {@code List-Unsubscribe} and {@code
 *     List-Unsubscribe-Post}
 */
public record OutboundEmail(
        String reference,
        String fromEmail,
        String fromName,
        String replyTo,
        String to,
        String subject,
        String html,
        String text,
        Map<String, String> headers,
        boolean trackOpens,
        boolean trackClicks,
        Predicate<String> internalLink) {
    @Override
    public boolean equals(Object obj) {
        return obj instanceof OutboundEmail other
                && Objects.equals(reference, other.reference)
                && Objects.equals(fromEmail, other.fromEmail)
                && Objects.equals(fromName, other.fromName)
                && Objects.equals(replyTo, other.replyTo)
                && Objects.equals(to, other.to)
                && Objects.equals(subject, other.subject)
                && Objects.equals(html, other.html)
                && Objects.equals(text, other.text)
                && Objects.equals(headers, other.headers)
                && trackOpens == other.trackOpens
                && trackClicks == other.trackClicks;
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                reference,
                fromEmail,
                fromName,
                replyTo,
                to,
                subject,
                html,
                text,
                headers,
                trackOpens,
                trackClicks);
    }

    public OutboundEmail(
            String reference,
            String fromEmail,
            String fromName,
            String replyTo,
            String to,
            String subject,
            String html,
            String text,
            Map<String, String> headers) {
        this(
                reference,
                fromEmail,
                fromName,
                replyTo,
                to,
                subject,
                html,
                text,
                headers,
                false,
                false,
                ignored -> false);
    }

    public static final String MESSAGE_ID = "Message-ID";
    public static final String LIST_UNSUBSCRIBE = "List-Unsubscribe";
    public static final String LIST_UNSUBSCRIBE_POST = "List-Unsubscribe-Post";

    /** RFC 5322 field names: printable ASCII except the colon. */
    private static final Pattern HEADER_NAME = Pattern.compile("[!-9;-~]{1,76}");

    public OutboundEmail {
        Objects.requireNonNull(internalLink);
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(fromEmail, "fromEmail");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(html, "html");
        requireSingleLine(fromName, "fromName");
        requireSingleLine(subject, "subject");
        headers = copyHeaders(headers);
    }

    /** An email from the connection's sender and reply-to address. */
    public static OutboundEmail from(
            EmailConnection connection,
            String reference,
            String to,
            String subject,
            String html,
            String text,
            Map<String, String> headers) {
        return from(
                connection,
                reference,
                to,
                subject,
                html,
                text,
                headers,
                false,
                false,
                ignored -> false);
    }

    /** A delivery with its saved per-message tracking choices and workspace link policy. */
    public static OutboundEmail from(
            EmailConnection connection,
            String reference,
            String to,
            String subject,
            String html,
            String text,
            Map<String, String> headers,
            boolean trackOpens,
            boolean trackClicks,
            Predicate<String> internalLink) {
        return new OutboundEmail(
                reference,
                connection.fromEmail(),
                connection.fromName(),
                connection.replyTo(),
                to,
                subject,
                html,
                text,
                headers,
                trackOpens,
                trackClicks,
                internalLink);
    }

    /** The {@code Message-ID} header, or {@code null}. */
    public String messageId() {
        return headers.get(MESSAGE_ID);
    }

    private static Map<String, String> copyHeaders(Map<String, String> headers) {
        Map<String, String> copy = new LinkedHashMap<>();

        if (headers == null) {
            return Map.of();
        }

        headers.forEach((name, value) -> {
            if (name == null || !HEADER_NAME.matcher(name).matches()) {
                throw new IllegalArgumentException("Invalid header name");
            }

            requireSingleLine(value, name);
            copy.put(name, Objects.requireNonNull(value, name));
        });

        return Map.copyOf(copy);
    }

    private static void requireSingleLine(String value, String name) {
        if (value != null && (value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0)) {
            throw new IllegalArgumentException(name + " must be a single line");
        }
    }

    @Override
    public String toString() {
        return "OutboundEmail[reference="
                + reference
                + ", toDomain="
                + domainOf(to)
                + ", headers="
                + headers.keySet()
                + "]";
    }

    /** The domain part of an address, which is safe to log. */
    public static String domainOf(String address) {
        int at = address == null ? -1 : address.lastIndexOf('@');

        return at < 0 ? "?" : address.substring(at + 1);
    }
}
