// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.resend;

import com.libreoutbox.provider.api.FeedbackEvent;
import com.libreoutbox.provider.api.FeedbackRejectedException;
import com.libreoutbox.provider.api.FeedbackRejectedException.Reason;
import com.libreoutbox.provider.api.FeedbackRequest;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Verifies the signature of a Resend webhook call: HMAC-SHA256 over {@code id.timestamp.body} with
 * the webhook's signing secret, as Svix defines it. The signature header lists several signatures
 * while a secret is being rotated.
 */
final class ResendSignature {
    static final String ID = "svix-id";
    static final String TIMESTAMP = "svix-timestamp";
    static final String SIGNATURE = "svix-signature";

    private static final String SECRET_PREFIX = "whsec_";
    private static final String VERSION_PREFIX = "v1,";
    private static final String ALGORITHM = "HmacSHA256";
    private static final int MIN_KEY_BYTES = 16;

    /** Every delivery attempt is signed with its own time, so older calls are not genuine ones. */
    private static final Duration TOLERANCE = Duration.ofMinutes(5);

    private static final Pattern EPOCH_SECONDS = Pattern.compile("\\d{1,12}");
    private static final Pattern SPACE = Pattern.compile(" ");

    private ResendSignature() {}

    /**
     * Verifies the call.
     *
     * @return the event id, which stays the same when Resend delivers the event again
     */
    static String verify(String secret, FeedbackRequest request, Clock clock)
            throws FeedbackRejectedException {
        if (secret == null) {
            throw unauthenticated();
        }

        String id = header(request, ID);
        String timestamp = header(request, TIMESTAMP);
        String signatures = header(request, SIGNATURE);

        if (id.length() > FeedbackEvent.MAX_EVENT_ID_LENGTH || !isCurrent(timestamp, clock)) {
            throw unauthenticated();
        }

        byte[] expected = sign(key(secret), id, timestamp, request.body());
        boolean valid = false;

        for (String signature : SPACE.split(signatures, -1)) {
            valid |= matches(signature, expected);
        }

        if (!valid) {
            throw unauthenticated();
        }

        return id;
    }

    static byte[] sign(byte[] key, String id, String timestamp, byte[] body) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(key, ALGORITHM));
            mac.update((id + "." + timestamp + ".").getBytes(StandardCharsets.UTF_8));

            return mac.doFinal(body);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("HMAC-SHA256 is not available", exception);
        }
    }

    private static boolean matches(String signature, byte[] expected) {
        if (!signature.startsWith(VERSION_PREFIX)) {
            return false;
        }

        try {
            return MessageDigest.isEqual(
                    Base64.getDecoder().decode(signature.substring(VERSION_PREFIX.length())),
                    expected);
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static boolean isCurrent(String timestamp, Clock clock) {
        if (!EPOCH_SECONDS.matcher(timestamp).matches()) {
            return false;
        }

        Instant sent = Instant.ofEpochSecond(Long.parseLong(timestamp));

        return Duration.between(sent, clock.instant()).abs().compareTo(TOLERANCE) <= 0;
    }

    private static byte[] key(String secret) throws FeedbackRejectedException {
        String trimmed = secret.trim();
        String encoded =
                trimmed.startsWith(SECRET_PREFIX)
                        ? trimmed.substring(SECRET_PREFIX.length())
                        : trimmed;

        try {
            byte[] key = Base64.getDecoder().decode(encoded);

            if (key.length >= MIN_KEY_BYTES) {
                return key;
            }
        } catch (IllegalArgumentException exception) {
            throw new FeedbackRejectedException(Reason.UNAUTHENTICATED, exception);
        }

        throw unauthenticated();
    }

    private static String header(FeedbackRequest request, String name)
            throws FeedbackRejectedException {
        return request.header(name)
                .filter(value -> !value.isBlank())
                .orElseThrow(ResendSignature::unauthenticated);
    }

    private static FeedbackRejectedException unauthenticated() {
        return new FeedbackRejectedException(Reason.UNAUTHENTICATED);
    }
}
