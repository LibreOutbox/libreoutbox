// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.Builder;

/**
 * A request to send one templated email to a contact, used by the REST API, sequences and
 * campaigns. Build it with {@code builder()}.
 *
 * @param workspaceId the workspace (required)
 * @param contactId the recipient contact (required); its current email address is used
 * @param templateKey the template (required)
 * @param templateRevisionId a pinned revision to render (for example the one a campaign was
 *     launched with), or {@code null} for the template's published revision
 * @param data the {@code {{data.*}}} variables
 * @param variables extra top-level template variables, for example the campaign's name and data
 *     under the name "campaign"; the names LibreOutbox sets itself ({@link #RESERVED_VARIABLES})
 *     are rejected
 * @param origin what creates the message (required)
 * @param originRef a reference within the origin, such as a sequence run id, or {@code null}
 * @param campaignId the campaign, or {@code null}
 * @param priority the delivery priority (default {@link DeliveryPriority#STANDARD})
 * @param idempotencyKey makes repeated calls return the original message (unique per workspace), or
 *     {@code null}
 * @param providerId the provider, or {@code null} for the workspace default at send time
 * @param expiresAt optional deadline for handing the message to a provider
 * @param tracking overrides the workspace's open and click tracking defaults (default: none)
 */
@Builder
public record EnqueueCommand(
        UUID workspaceId,
        UUID contactId,
        String templateKey,
        UUID templateRevisionId,
        Map<String, Object> data,
        Map<String, Object> variables,
        MessageOrigin origin,
        String originRef,
        UUID campaignId,
        DeliveryPriority priority,
        String idempotencyKey,
        UUID providerId,
        TrackingOverride tracking,
        Instant expiresAt) {
    /** Top-level template variables LibreOutbox sets itself. */
    public static final Set<String> RESERVED_VARIABLES =
            Set.of("contact", "data", "workspace", "unsubscribeUrl");

    public static final int MAX_IDEMPOTENCY_KEY_LENGTH = 200;
    public static final int MAX_ORIGIN_REF_LENGTH = 200;

    public EnqueueCommand {
        Objects.requireNonNull(workspaceId, "workspaceId");
        Objects.requireNonNull(contactId, "contactId");
        Objects.requireNonNull(templateKey, "templateKey");
        Objects.requireNonNull(origin, "origin");
        data = copy(data);
        variables = copy(variables);
        priority = priority == null ? DeliveryPriority.STANDARD : priority;
        tracking = tracking == null ? TrackingOverride.NONE : tracking;
        requireNoReservedVariables(variables);
        requireMaxLength(idempotencyKey, MAX_IDEMPOTENCY_KEY_LENGTH, "idempotencyKey");
        requireMaxLength(originRef, MAX_ORIGIN_REF_LENGTH, "originRef");

        if (idempotencyKey != null && idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("idempotencyKey must not be blank");
        }
    }

    private static Map<String, Object> copy(Map<String, Object> values) {
        return values == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }

    private static void requireNoReservedVariables(Map<String, Object> variables) {
        for (String name : variables.keySet()) {
            if (RESERVED_VARIABLES.contains(name)) {
                throw new IllegalArgumentException("Reserved template variable: " + name);
            }
        }
    }

    private static void requireMaxLength(String value, int max, String name) {
        if (value != null && value.length() > max) {
            throw new IllegalArgumentException(name + " must not exceed " + max + " characters");
        }
    }

    /** Omits data and variables, which may contain personal data. */
    @Override
    public String toString() {
        return "EnqueueCommand[workspaceId="
                + workspaceId
                + ", contactId="
                + contactId
                + ", templateKey="
                + templateKey
                + ", origin="
                + origin
                + "]";
    }
}
