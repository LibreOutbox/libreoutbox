// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.resend;

import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.resend.client.ResendSendRequest;
import com.libreoutbox.provider.resend.client.ResendTag;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Turns outbound emails into Resend requests and their idempotency keys. */
final class ResendMessages {
    /** The tag with the message reference; Resend allows letters, digits, "_" and "-". */
    static final String REFERENCE_TAG = "libreoutbox_message_id";

    private static final String BATCH_KEY_PREFIX = "libreoutbox-batch-";

    /** Characters that RFC 5322 allows in a display name only inside a quoted string. */
    private static final Pattern SPECIALS = Pattern.compile("[()<>\\[\\]:;@\\\\,.\"]");

    private static final Pattern QUOTED_PAIR = Pattern.compile("([\\\\\"])");

    private ResendMessages() {}

    /**
     * The request of one email. {@code Message-ID} is left out because Resend assigns its own. A
     * missing text body is sent as an empty one, because Resend would otherwise generate it.
     */
    static ResendSendRequest request(OutboundEmail email) {
        Map<String, String> headers = new LinkedHashMap<>();
        email.headers()
                .forEach((name, value) -> {
                    if (!OutboundEmail.MESSAGE_ID.equalsIgnoreCase(name)) {
                        headers.put(name, value);
                    }
                });

        return new ResendSendRequest(
                sender(email.fromName(), email.fromEmail()),
                List.of(email.to()),
                email.replyTo(),
                email.subject(),
                email.html(),
                email.text() == null ? "" : email.text(),
                headers,
                List.of(new ResendTag(REFERENCE_TAG, email.reference())));
    }

    /**
     * The key of a batch: the same messages have the same key in any order, so a batch that is
     * submitted again as a whole is recognised.
     */
    static String batchKey(List<OutboundEmail> emails) {
        String references =
                emails.stream()
                        .map(OutboundEmail::reference)
                        .sorted()
                        .collect(Collectors.joining("\n"));

        return BATCH_KEY_PREFIX + sha256(references);
    }

    static String sender(String name, String address) {
        if (name == null || name.isBlank()) {
            return address;
        }

        String display =
                SPECIALS.matcher(name).find()
                        ? '"' + QUOTED_PAIR.matcher(name).replaceAll("\\\\$1") + '"'
                        : name;

        return display + " <" + address + ">";
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
