// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.awsses;

import com.libreoutbox.provider.api.FeedbackRejectedException;
import com.libreoutbox.provider.api.FeedbackRejectedException.Reason;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.security.Signature;
import java.util.Base64;
import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * AWS SNS signature version 2. Keep the AWS-defined verifier isolated for future algorithm
 * migration.
 */
final class SnsSignatureVerifier {
    private static final List<String> NOTIFICATION =
            List.of("Message", "MessageId", "Subject", "Timestamp", "TopicArn", "Type");
    private static final List<String> CONTROL =
            List.of(
                    "Message",
                    "MessageId",
                    "SubscribeURL",
                    "Timestamp",
                    "Token",
                    "TopicArn",
                    "Type");

    private SnsSignatureVerifier() {}

    static void verify(JsonNode envelope, PublicKey key) throws FeedbackRejectedException {
        var fields = "Notification".equals(required(envelope, "Type")) ? NOTIFICATION : CONTROL;
        StringBuilder canonical = new StringBuilder();

        for (String name : fields) {
            if (!"Subject".equals(name) || envelope.has(name)) {
                canonical.append(name).append('\n').append(required(envelope, name)).append('\n');
            }
        }

        try {
            Signature verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(key);
            verifier.update(canonical.toString().getBytes(StandardCharsets.UTF_8));

            if (!verifier.verify(Base64.getDecoder().decode(required(envelope, "Signature")))) {
                throw new FeedbackRejectedException(Reason.UNAUTHENTICATED);
            }
        } catch (GeneralSecurityException | IllegalArgumentException exception) {
            throw new FeedbackRejectedException(Reason.UNAUTHENTICATED);
        }
    }

    static String required(JsonNode object, String name) throws FeedbackRejectedException {
        String value = object.path(name).stringValue();

        if (value == null || value.isBlank()) {
            throw new FeedbackRejectedException(Reason.MALFORMED);
        }

        return value;
    }
}
