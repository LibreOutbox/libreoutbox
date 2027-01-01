// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.resend;

import com.libreoutbox.provider.api.BounceType;
import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.FeedbackEvent;
import com.libreoutbox.provider.api.FeedbackHandler;
import com.libreoutbox.provider.api.FeedbackRejectedException;
import com.libreoutbox.provider.api.FeedbackRejectedException.Reason;
import com.libreoutbox.provider.api.FeedbackRequest;
import com.libreoutbox.provider.api.FeedbackType;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Resend webhooks, one event per call.
 *
 * <ul>
 *   <li>Authenticity: every call must carry a valid signature. Without a saved signing secret all
 *       calls are rejected; Resend repeats them for about a day.
 *   <li>Correlation: {@code email_id} is the id returned on submission, and the tags repeat the
 *       LibreOutbox message reference.
 *   <li>{@code email.suppressed} means Resend refuses the address after an earlier bounce or
 *       complaint: a hard bounce. {@code email.sent} and {@code email.scheduled} repeat what the
 *       submission said and are skipped, like events that are not about an outbound email.
 *   <li>Open events do not say what loaded the pixel, so opens by privacy proxies cannot be told
 *       apart.
 * </ul>
 */
final class ResendFeedbackHandler implements FeedbackHandler {
    private static final Pattern UUID_TEXT =
            Pattern.compile(
                    "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final int MAX_MESSAGE_ID = 1000;
    private static final int MAX_URL = 2048;

    private static final Map<String, FeedbackType> EVENTS =
            Map.of(
                    "email.delivered", FeedbackType.DELIVERED,
                    "email.delivery_delayed", FeedbackType.DEFERRED,
                    "email.bounced", FeedbackType.BOUNCED,
                    "email.suppressed", FeedbackType.BOUNCED,
                    "email.complained", FeedbackType.COMPLAINED,
                    "email.failed", FeedbackType.REJECTED,
                    "email.opened", FeedbackType.OPENED,
                    "email.clicked", FeedbackType.CLICKED);

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Clock clock;

    ResendFeedbackHandler(Clock clock) {
        this.clock = clock;
    }

    @Override
    public List<FeedbackEvent> parse(EmailConnection connection, FeedbackRequest request)
            throws FeedbackRejectedException {
        String id =
                ResendSignature.verify(
                        connection.secret(ResendSettings.SIGNING_SECRET), request, clock);
        JsonNode event = read(request.body());
        String name = text(event, "type");
        FeedbackType type = name == null ? null : EVENTS.get(name);

        if (type == null) {
            return List.of();
        }

        JsonNode data = event.path("data");
        String emailId = bounded(text(data, "email_id"), MAX_MESSAGE_ID);
        String reference = reference(data.path("tags"));

        if (emailId == null && reference == null) {
            return List.of();
        }

        return List.of(
                new FeedbackEvent(
                        id,
                        type,
                        type == FeedbackType.BOUNCED ? bounceType(name, data) : null,
                        emailId,
                        reference,
                        occurredAt(event),
                        type == FeedbackType.CLICKED
                                ? bounded(text(data.path("click"), "link"), MAX_URL)
                                : null,
                        false,
                        name));
    }

    private static JsonNode read(byte[] body) throws FeedbackRejectedException {
        try {
            JsonNode root = JSON.readTree(body);

            if (root != null && root.isObject()) {
                return root;
            }
        } catch (JacksonException exception) {
            throw new FeedbackRejectedException(Reason.MALFORMED, exception);
        }

        throw new FeedbackRejectedException(Reason.MALFORMED);
    }

    /** Only {@code Permanent} is final; {@code Transient} and {@code Undetermined} are not. */
    private static BounceType bounceType(String name, JsonNode data) {
        boolean permanent =
                "email.suppressed".equals(name)
                        || "Permanent".equals(text(data.path("bounce"), "type"));

        return permanent ? BounceType.HARD : BounceType.SOFT;
    }

    private static String reference(JsonNode tags) {
        String value = text(tags, ResendMessages.REFERENCE_TAG);

        return value != null && UUID_TEXT.matcher(value).matches() ? value : null;
    }

    private static Instant occurredAt(JsonNode event) {
        String value = text(event, "created_at");

        if (value == null) {
            return null;
        }

        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException exception) {
            return null;
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);

        return value.isString() && !value.stringValue().isBlank() ? value.stringValue() : null;
    }

    private static String bounded(String value, int max) {
        return value == null || value.length() > max ? null : value;
    }
}
