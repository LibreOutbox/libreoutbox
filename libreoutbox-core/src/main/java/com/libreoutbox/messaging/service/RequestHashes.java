// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.common.json.Json;
import com.libreoutbox.messaging.model.EnqueueCommand;
import com.libreoutbox.messaging.model.TrackingOverride;
import java.util.Collection;
import java.util.Map;
import java.util.TreeMap;

/**
 * Fingerprints of enqueue requests for idempotency: the SHA-256 of a canonical JSON form (keys
 * sorted at every level), so the same request always has the same hash regardless of key order.
 */
final class RequestHashes {
    private RequestHashes() {}

    static String of(EnqueueCommand command) {
        Map<String, Object> canonical = new TreeMap<>();
        canonical.put("campaignId", command.campaignId());
        canonical.put("providerId", command.providerId());
        canonical.put("contactId", command.contactId());
        canonical.put("data", command.data());
        canonical.put("origin", command.origin());
        canonical.put("originRef", command.originRef());
        canonical.put("priority", command.priority());
        canonical.put("templateKey", command.templateKey());
        canonical.put("templateRevisionId", command.templateRevisionId());
        canonical.put("variables", command.variables());

        // Only present when set, so hashes of requests without an override stay unchanged.
        if (command.expiresAt() != null) {
            canonical.put("expiresAt", command.expiresAt().toString());
        }

        if (!TrackingOverride.NONE.equals(command.tracking())) {
            canonical.put("trackOpens", command.tracking().opens());
            canonical.put("trackClicks", command.tracking().clicks());
        }

        return Hashes.sha256Hex(Json.write(sorted(canonical)));
    }

    private static Object sorted(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> sorted = new TreeMap<>();
            map.forEach((key, nested) -> sorted.put(String.valueOf(key), sorted(nested)));

            return sorted;
        }

        if (value instanceof Collection<?> items) {
            return items.stream().map(RequestHashes::sorted).toList();
        }

        return value;
    }
}
