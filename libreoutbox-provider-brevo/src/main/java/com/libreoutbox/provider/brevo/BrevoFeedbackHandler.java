// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.brevo;

import com.libreoutbox.provider.api.BounceType;
import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.FeedbackAuthenticity;
import com.libreoutbox.provider.api.FeedbackEvent;
import com.libreoutbox.provider.api.FeedbackHandler;
import com.libreoutbox.provider.api.FeedbackRejectedException;
import com.libreoutbox.provider.api.FeedbackRejectedException.Reason;
import com.libreoutbox.provider.api.FeedbackRequest;
import com.libreoutbox.provider.api.FeedbackType;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Brevo transactional webhooks (single events, or arrays when batching is enabled on the webhook).
 *
 * <ul>
 *   <li>Correlation: Brevo echoes the {@code X-Mailin-custom} submission header, which carries the
 *       LibreOutbox message reference; its {@code message-id} is the id returned on submission.
 *   <li>Authenticity: Brevo does not sign webhooks. Besides the unguessable connection URL, a
 *       connection can require a token, which Brevo sends as bearer token (webhook {@code auth}
 *       setting) or as the password of HTTP basic authentication in the webhook URL.
 *   <li>Brevo assigns no event id, so the SHA-256 of the canonical event identifies redeliveries.
 *   <li>{@code request} (sent), {@code unique_opened} and {@code unique_proxy_open} repeat what
 *       other events say; {@code error} has no common meaning. They are skipped. {@code blocked}
 *       means Brevo refuses the address (for example after an earlier hard bounce): a hard bounce.
 * </ul>
 */
final class BrevoFeedbackHandler implements FeedbackHandler {
    private static final Pattern UUID_TEXT =
            Pattern.compile(
                    "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final Pattern PIPE = Pattern.compile("\\|");
    private static final Pattern EPOCH_SECONDS = Pattern.compile("\\d{1,12}");
    private static final int MAX_MESSAGE_ID = 1000;
    private static final int MAX_URL = 2048;

    private static final Map<String, Mapping> EVENTS =
            Map.ofEntries(
                    Map.entry("delivered", new Mapping(FeedbackType.DELIVERED, null, false)),
                    Map.entry("deferred", new Mapping(FeedbackType.DEFERRED, null, false)),
                    Map.entry(
                            "soft_bounce",
                            new Mapping(FeedbackType.BOUNCED, BounceType.SOFT, false)),
                    Map.entry(
                            "hard_bounce",
                            new Mapping(FeedbackType.BOUNCED, BounceType.HARD, false)),
                    Map.entry(
                            "invalid_email",
                            new Mapping(FeedbackType.BOUNCED, BounceType.HARD, false)),
                    Map.entry("blocked", new Mapping(FeedbackType.BOUNCED, BounceType.HARD, false)),
                    Map.entry("spam", new Mapping(FeedbackType.COMPLAINED, null, false)),
                    Map.entry("opened", new Mapping(FeedbackType.OPENED, null, false)),
                    // Apple Mail Privacy Protection preloads images without a human open.
                    Map.entry("proxy_open", new Mapping(FeedbackType.OPENED, null, true)),
                    Map.entry("click", new Mapping(FeedbackType.CLICKED, null, false)),
                    Map.entry("unsubscribed", new Mapping(FeedbackType.UNSUBSCRIBED, null, false)));

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private record Mapping(FeedbackType type, BounceType bounceType, boolean automated) {}

    @Override
    public List<FeedbackEvent> parse(EmailConnection connection, FeedbackRequest request)
            throws FeedbackRejectedException {
        String token = connection.secret(BrevoEmailProvider.WEBHOOK_TOKEN);

        if (token != null && !FeedbackAuthenticity.hasToken(request, token)) {
            throw new FeedbackRejectedException(Reason.UNAUTHENTICATED);
        }

        List<FeedbackEvent> events = new ArrayList<>();

        for (Map<?, ?> event : events(request.body())) {
            toEvent(event).ifPresent(events::add);
        }

        return events;
    }

    private static List<Map<?, ?>> events(byte[] body) throws FeedbackRejectedException {
        Object root;

        try {
            root = JSON.readValue(body, Object.class);
        } catch (JacksonException exception) {
            throw new FeedbackRejectedException(Reason.MALFORMED, exception);
        }

        if (root instanceof Map<?, ?> event) {
            return List.of(event);
        }

        if (root instanceof List<?> batch && batch.stream().allMatch(Map.class::isInstance)) {
            return batch.stream().<Map<?, ?>>map(Map.class::cast).toList();
        }

        throw new FeedbackRejectedException(Reason.MALFORMED);
    }

    private static Optional<FeedbackEvent> toEvent(Map<?, ?> event) {
        String name = text(event, "event");
        Mapping mapping = name == null ? null : EVENTS.get(name);

        if (mapping == null) {
            return Optional.empty();
        }

        String providerMessageId = bounded(text(event, "message-id"), MAX_MESSAGE_ID);
        String reference = reference(event);

        if (providerMessageId == null && reference == null) {
            return Optional.empty();
        }

        return Optional.of(
                new FeedbackEvent(
                        FeedbackAuthenticity.eventId("brevo", canonical(event)),
                        mapping.type(),
                        mapping.bounceType(),
                        providerMessageId,
                        reference,
                        occurredAt(event),
                        mapping.type() == FeedbackType.CLICKED
                                ? bounded(text(event, "link"), MAX_URL)
                                : null,
                        mapping.automated(),
                        name));
    }

    /** The message reference from {@code X-Mailin-custom}: "key:value" pairs separated by "|". */
    private static String reference(Map<?, ?> event) {
        String custom =
                event.entrySet().stream()
                        .filter(entry ->
                                BrevoEmailProvider.CUSTOM_HEADER.equalsIgnoreCase(
                                        String.valueOf(entry.getKey())))
                        .map(Map.Entry::getValue)
                        .filter(String.class::isInstance)
                        .map(String.class::cast)
                        .findFirst()
                        .orElse(null);

        if (custom == null) {
            return null;
        }

        for (String pair : PIPE.split(custom, -1)) {
            String trimmed = pair.trim();
            String prefix = BrevoEmailProvider.REFERENCE_KEY + ":";

            if (trimmed.startsWith(prefix)) {
                String value = trimmed.substring(prefix.length()).trim();

                return UUID_TEXT.matcher(value).matches() ? value : null;
            }
        }

        return null;
    }

    /** {@code ts_event} is when the event happened; {@code ts} is the older field. */
    private static Instant occurredAt(Map<?, ?> event) {
        Long seconds = epochSeconds(event.get("ts_event"));

        if (seconds == null) {
            seconds = epochSeconds(event.get("ts"));
        }

        return seconds == null ? null : Instant.ofEpochSecond(seconds);
    }

    private static Long epochSeconds(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }

        if (value instanceof String text && EPOCH_SECONDS.matcher(text).matches()) {
            return Long.parseLong(text);
        }

        return null;
    }

    private static String text(Map<?, ?> event, String key) {
        return event.get(key) instanceof String value && !value.isBlank() ? value : null;
    }

    private static String bounded(String value, int max) {
        return value == null || value.length() > max ? null : value;
    }

    /** The event with keys sorted at every level, so redeliveries hash identically. */
    static String canonical(Object value) {
        return JSON.writeValueAsString(sorted(value));
    }

    private static Object sorted(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> sorted = new TreeMap<>();
            map.forEach((key, child) -> sorted.put(String.valueOf(key), sorted(child)));

            return sorted;
        }

        if (value instanceof List<?> list) {
            return list.stream().map(BrevoFeedbackHandler::sorted).toList();
        }

        return value;
    }
}
