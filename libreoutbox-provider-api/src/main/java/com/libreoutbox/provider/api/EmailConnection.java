// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * A provider connection ready for sending, with validated settings and decrypted secrets. Never log
 * or serialize it beyond {@link #toString()}, which hides secrets.
 *
 * @param id the connection
 * @param workspaceId the owning workspace
 * @param type the provider type
 * @param fromEmail the sender address
 * @param fromName the sender display name, or {@code null}
 * @param replyTo the reply-to address, or {@code null}
 * @param settings the non-secret settings (integers as {@link Long})
 * @param secrets the decrypted secret settings
 */
public record EmailConnection(
        UUID id,
        UUID workspaceId,
        String type,
        String fromEmail,
        String fromName,
        String replyTo,
        Map<String, Object> settings,
        Map<String, String> secrets) {

    public EmailConnection {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(fromEmail, "fromEmail");
        settings = settings == null ? Map.of() : Map.copyOf(settings);
        secrets = secrets == null ? Map.of() : Map.copyOf(secrets);
    }

    /** A text or host name setting, or {@code null}. */
    public String text(String name) {
        return settings.get(name) instanceof String value ? value : null;
    }

    /** An integer setting, or {@code fallback} when it is absent. */
    public long number(String name, long fallback) {
        return settings.get(name) instanceof Number value ? value.longValue() : fallback;
    }

    /** A boolean setting, or {@code false} when it is absent. */
    public boolean flag(String name) {
        return Boolean.TRUE.equals(settings.get(name));
    }

    /** A secret setting, or {@code null}. */
    public String secret(String name) {
        return secrets.get(name);
    }

    @Override
    public String toString() {
        return "EmailConnection[id="
                + id
                + ", type="
                + type
                + ", settings="
                + settings
                + ", secrets="
                + secrets.keySet()
                + "]";
    }
}
