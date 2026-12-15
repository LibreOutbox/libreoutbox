// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.awsses;

import static com.libreoutbox.provider.awsses.AwsSesProviderTest.TOPIC;

import com.libreoutbox.provider.api.FeedbackRequest;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.security.Signature;
import java.util.Base64;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

final class SnsSamples {
    private SnsSamples() {}

    static final String URL =
            "https://sns.eu-central-1.amazonaws.com/SimpleNotificationService-"
                    + "a".repeat(32)
                    + ".pem";
    private static final String NOW = "2026-01-01T00:00:00Z";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final KeyPair SIGNING = generateKeys();

    private static KeyPair generateKeys() {
        try {
            return KeyPairGenerator.getInstance("RSA").generateKeyPair();
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException(failure);
        }
    }

    static PublicKey publicKey() {
        return SIGNING.getPublic();
    }

    static ObjectNode event(String name, String field) {
        ObjectNode event = JSON.createObjectNode().put("eventType", name);
        ObjectNode mail = event.putObject("mail").put("messageId", "ses-id");
        ObjectNode tags = mail.putObject("tags");
        tags.putArray("ses:configuration-set").add("outbox");
        tags.putArray("libreoutbox-message-id").add("reference");
        event.putObject(field)
                .put("timestamp", NOW)
                .put("link", "https://example.org/news")
                .put("bounceType", "Permanent");
        return event;
    }

    static ObjectNode signed(String type, String message) throws GeneralSecurityException {
        ObjectNode envelope =
                JSON.createObjectNode()
                        .put("Message", message)
                        .put("Type", type)
                        .put("TopicArn", TOPIC)
                        .put("SignatureVersion", "2")
                        .put("MessageId", "sns-id")
                        .put("Timestamp", NOW)
                        .put("SigningCertURL", URL);
        String fields = "Message\n" + message + "\nMessageId\nsns-id\n";
        if ("Notification".equals(type)) {
            envelope.put("Subject", "Email");
            fields += "Subject\nEmail\nTimestamp\n" + NOW + "\n";
        } else {
            envelope.put("SubscribeURL", "https://example.org/confirm").put("Token", "token");
            fields +=
                    "SubscribeURL\nhttps://example.org/confirm\nTimestamp\n"
                            + NOW
                            + "\nToken\ntoken\n";
        }
        fields += "TopicArn\n" + TOPIC + "\nType\n" + type + "\n";
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(SIGNING.getPrivate());
        signature.update(fields.getBytes(StandardCharsets.UTF_8));
        return envelope.put("Signature", Base64.getEncoder().encodeToString(signature.sign()));
    }

    static FeedbackRequest request(ObjectNode envelope) {
        return new FeedbackRequest(Map.of(), JSON.writeValueAsBytes(envelope));
    }
}
