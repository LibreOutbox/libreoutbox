// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

import java.util.List;

/**
 * What is kept of a rendered message: the subject, tracked links and token hashes.
 *
 * @param subject the rendered subject
 * @param links original URLs of tracked links, by index
 * @param trackingTokenHash SHA-256 of the tracking token
 * @param unsubscribeTokenHash SHA-256 of the unsubscribe token
 */
public record MessageContent(
        String subject, List<String> links, String trackingTokenHash, String unsubscribeTokenHash) {

    public MessageContent {
        links = List.copyOf(links);
    }

    @Override
    public String toString() {
        return "MessageContent[links=" + links.size() + "]";
    }
}
