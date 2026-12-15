// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.awsses;

import static com.libreoutbox.provider.awsses.SnsSignatureVerifier.required;

import com.libreoutbox.provider.api.BounceType;
import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.FeedbackEvent;
import com.libreoutbox.provider.api.FeedbackRejectedException;
import com.libreoutbox.provider.api.FeedbackRejectedException.Reason;
import com.libreoutbox.provider.api.FeedbackType;
import com.libreoutbox.provider.api.PrivacyProxyPolicy;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;

final class AwsSesEvents {
    private record Mapping(FeedbackType type, String field) {}

    private static final Map<String, Mapping> EVENTS =
            Map.of(
                    "Delivery", new Mapping(FeedbackType.DELIVERED, "delivery"),
                    "DeliveryDelay", new Mapping(FeedbackType.DEFERRED, "deliveryDelay"),
                    "Bounce", new Mapping(FeedbackType.BOUNCED, "bounce"),
                    "Complaint", new Mapping(FeedbackType.COMPLAINED, "complaint"),
                    "Click", new Mapping(FeedbackType.CLICKED, "click"),
                    "Open", new Mapping(FeedbackType.OPENED, "open"),
                    "Reject", new Mapping(FeedbackType.REJECTED, "reject"));

    private AwsSesEvents() {}

    static List<FeedbackEvent> parse(EmailConnection connection, JsonNode event, String id)
            throws FeedbackRejectedException {
        if (event == null || !event.isObject()) {
            throw new FeedbackRejectedException(Reason.MALFORMED);
        }

        String name = required(event, "eventType");
        Mapping mapping = EVENTS.get(name);

        if (mapping == null) {
            return List.of();
        }

        JsonNode mail = event.path("mail");
        JsonNode tags = mail.path("tags");

        if (!connection
                .text(AwsSesSettings.SET)
                .equals(tags.path("ses:configuration-set").path(0).stringValue())) {
            throw new FeedbackRejectedException(Reason.UNAUTHENTICATED);
        }

        String reference = tags.path(AwsSesMessages.REFERENCE).path(0).stringValue();
        String providerId = required(mail, "messageId");
        JsonNode detail = event.path(mapping.field());

        if (!detail.isObject()
                || providerId.length() > 1000
                || id.length() > FeedbackEvent.MAX_EVENT_ID_LENGTH) {
            throw new FeedbackRejectedException(Reason.MALFORMED);
        }

        // An ISP report that the email is not spam is not a complaint.
        JsonNode complaintType = detail.path("complaintFeedbackType");

        if (mapping.type() == FeedbackType.COMPLAINED
                && complaintType.isString()
                && "not-spam".equals(complaintType.stringValue())) {
            return List.of();
        }

        BounceType bounce = null;

        if (mapping.type() == FeedbackType.BOUNCED) {
            bounce =
                    "Permanent".equals(required(detail, "bounceType"))
                            ? BounceType.HARD
                            : BounceType.SOFT;
        }

        String url = mapping.type() == FeedbackType.CLICKED ? required(detail, "link") : null;
        JsonNode userAgent = detail.path("userAgent");
        boolean automated =
                mapping.type() == FeedbackType.OPENED
                        && userAgent.isString()
                        && PrivacyProxyPolicy.isAutomated(userAgent.stringValue());
        String timestamp = detail.path("timestamp").stringValue();

        try {
            return List.of(
                    new FeedbackEvent(
                            id,
                            mapping.type(),
                            bounce,
                            providerId,
                            reference,
                            timestamp == null ? null : Instant.parse(timestamp),
                            url,
                            automated,
                            name));
        } catch (DateTimeParseException exception) {
            throw new FeedbackRejectedException(Reason.MALFORMED);
        }
    }
}
