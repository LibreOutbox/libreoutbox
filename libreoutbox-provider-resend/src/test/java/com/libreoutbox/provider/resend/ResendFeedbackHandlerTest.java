// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.resend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.libreoutbox.provider.api.BounceType;
import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.FeedbackEvent;
import com.libreoutbox.provider.api.FeedbackRejectedException;
import com.libreoutbox.provider.api.FeedbackRejectedException.Reason;
import com.libreoutbox.provider.api.FeedbackRequest;
import com.libreoutbox.provider.api.FeedbackType;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class ResendFeedbackHandlerTest {
    private static final String REFERENCE = "0f8b3a52-6d0e-4a52-9d8e-1f2a3b4c5d6e";
    private static final Instant NOW = ResendTestSupport.NOW;

    private final ResendFeedbackHandler handler =
            new ResendFeedbackHandler(ResendTestSupport.CLOCK);
    private final EmailConnection connection = connection(ResendTestSupport.SIGNING_SECRET);

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "email.delivered||DELIVERED|",
                "email.delivery_delayed||DEFERRED|",
                "email.bounced|,\"bounce\":{\"type\":\"Permanent\"}|BOUNCED|HARD",
                "email.bounced|,\"bounce\":{\"type\":\"Transient\"}|BOUNCED|SOFT",
                "email.bounced|,\"bounce\":{\"type\":\"Undetermined\"}|BOUNCED|SOFT",
                "email.bounced||BOUNCED|SOFT",
                "email.suppressed||BOUNCED|HARD",
                "email.complained||COMPLAINED|",
                "email.failed|,\"failed\":{\"reason\":\"reached_daily_quota\"}|REJECTED|",
                "email.opened||OPENED|"
            })
    void given_resendEvent_when_parse_then_normalized(
            String name, String extra, FeedbackType type, BounceType bounce) throws Exception {
        // GIVEN
        String body = ResendTestSupport.event(name, REFERENCE, extra == null ? "" : extra);

        // WHEN
        List<FeedbackEvent> events = handler.parse(connection, ResendTestSupport.signed(body));

        // THEN
        assertThat(events)
                .containsExactly(
                        new FeedbackEvent(
                                "msg_1",
                                type,
                                bounce,
                                "56761188-7520-42d8-8898-ff6fc54ce618",
                                REFERENCE,
                                Instant.parse("2026-12-30T17:59:58.126Z"),
                                null,
                                false,
                                name));
    }

    @Test
    void given_click_when_parse_then_linkKept() throws Exception {
        // GIVEN
        String body =
                ResendTestSupport.event(
                        "email.clicked",
                        REFERENCE,
                        ",\"click\":{\"link\":\"https://example.org/x\",\"ipAddress\":\"192.0.2.1\"}");

        // WHEN
        List<FeedbackEvent> events = handler.parse(connection, ResendTestSupport.signed(body));

        // THEN
        assertThat(events)
                .singleElement()
                .extracting(FeedbackEvent::url)
                .isEqualTo("https://example.org/x");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"type\":\"email.sent\",\"data\":{\"email_id\":\"a\"}}",
                "{\"type\":\"contact.created\",\"data\":{\"email_id\":\"a\"}}",
                "{\"type\":\"email.delivered\",\"data\":{}}",
                "{\"type\":\"email.delivered\",\"data\":{\"tags\":{\"libreoutbox_message_id\":\"x\"}}}",
                "{\"type\":\"email.delivered\"}",
                "{}"
            })
    void given_eventWithoutMeaningOrMessage_when_parse_then_skipped(String body) throws Exception {
        // WHEN
        List<FeedbackEvent> events = handler.parse(connection, ResendTestSupport.signed(body));

        // THEN
        assertThat(events).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"created_at\":\"yesterday\",", ""})
    void given_unusableTime_when_parse_then_eventWithoutTime(String time) throws Exception {
        // GIVEN
        String body =
                "{\"type\":\"email.delivered\"," + time + "\"data\":{\"email_id\":\"email-1\"}}";

        // WHEN
        List<FeedbackEvent> events = handler.parse(connection, ResendTestSupport.signed(body));

        // THEN
        assertThat(events)
                .singleElement()
                .satisfies(event -> {
                    assertThat(event.occurredAt()).isNull();
                    assertThat(event.reference()).isNull();
                    assertThat(event.providerMessageId()).isEqualTo("email-1");
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "42", "not json", ""})
    void given_signedInvalidBody_when_parse_then_malformed(String body) {
        // GIVEN
        FeedbackRequest request = ResendTestSupport.signed(body);

        // WHEN
        FeedbackRejectedException failure = rejection(connection, request);

        // THEN
        assertThat(failure.reason()).isEqualTo(Reason.MALFORMED);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"whsec_", "whsec_c2hvcnQ=", "whsec_not base64!"})
    void given_missingOrUnusableSecret_when_parse_then_unauthenticated(String secret) {
        // GIVEN
        FeedbackRequest request =
                ResendTestSupport.signed(ResendTestSupport.event("email.delivered", REFERENCE, ""));

        // WHEN
        FeedbackRejectedException failure = rejection(connection(secret), request);

        // THEN
        assertThat(failure.reason()).isEqualTo(Reason.UNAUTHENTICATED);
    }

    static Stream<Arguments> forgedCalls() {
        String body = ResendTestSupport.event("email.delivered", REFERENCE, "");
        String valid = ResendTestSupport.signature("msg_1", NOW, body);
        Instant old = NOW.minus(Duration.ofMinutes(5)).minusSeconds(1);
        Instant future = NOW.plus(Duration.ofMinutes(5)).plusSeconds(1);
        String longId = "m".repeat(129);

        return Stream.of(
                Arguments.of(ResendTestSupport.webhook("msg_1", NOW, valid, body + " ")),
                Arguments.of(ResendTestSupport.webhook("msg_2", NOW, valid, body)),
                Arguments.of(ResendTestSupport.webhook("msg_1", NOW.plusSeconds(1), valid, body)),
                Arguments.of(
                        ResendTestSupport.webhook(
                                "msg_1",
                                NOW,
                                valid.replace("v1,", "v2,") + " v1,%% " + valid.substring(3),
                                body)),
                Arguments.of(
                        ResendTestSupport.webhook(
                                "msg_1",
                                old,
                                ResendTestSupport.signature("msg_1", old, body),
                                body)),
                Arguments.of(
                        ResendTestSupport.webhook(
                                "msg_1",
                                future,
                                ResendTestSupport.signature("msg_1", future, body),
                                body)),
                Arguments.of(
                        ResendTestSupport.webhook(
                                longId, NOW, ResendTestSupport.signature(longId, NOW, body), body)),
                Arguments.of(new FeedbackRequest(Map.of(), body.getBytes(StandardCharsets.UTF_8))),
                Arguments.of(
                        new FeedbackRequest(
                                Map.of(
                                        "svix-id", List.of("msg_1"),
                                        "svix-timestamp", List.of("now"),
                                        "svix-signature", List.of(valid)),
                                body.getBytes(StandardCharsets.UTF_8))));
    }

    @ParameterizedTest
    @MethodSource("forgedCalls")
    void given_callWithoutValidProof_when_parse_then_unauthenticated(FeedbackRequest request) {
        // WHEN
        FeedbackRejectedException failure = rejection(connection, request);

        // THEN
        assertThat(failure.reason()).isEqualTo(Reason.UNAUTHENTICATED);
    }

    @Test
    void given_severalSignatures_when_oneIsValid_then_accepted() throws Exception {
        // GIVEN
        String body = ResendTestSupport.event("email.delivered", REFERENCE, "");
        String signatures = "v1,AAAA " + ResendTestSupport.signature("msg_1", NOW, body);

        // WHEN
        List<FeedbackEvent> events =
                handler.parse(
                        connection, ResendTestSupport.webhook("msg_1", NOW, signatures, body));

        // THEN
        assertThat(events).hasSize(1);
    }

    /** Computed independently with {@code openssl dgst -sha256 -mac HMAC}. */
    @Test
    void given_knownInput_when_sign_then_matchesOpenssl() {
        // WHEN
        byte[] signature =
                ResendSignature.sign(
                        ResendTestSupport.KEY,
                        "msg_1",
                        "1700000000",
                        "{}".getBytes(StandardCharsets.UTF_8));

        // THEN
        assertThat(HexFormat.of().formatHex(signature))
                .isEqualTo("0e38a3a589cf7167164a23ddbc2f77b02a0ac06356707f7b037d89029937f4e5");
    }

    private FeedbackRejectedException rejection(EmailConnection target, FeedbackRequest request) {
        return catchThrowableOfType(
                FeedbackRejectedException.class, () -> handler.parse(target, request));
    }

    private static EmailConnection connection(String secret) {
        return ResendTestSupport.connection(
                ResendTestSupport.API_KEY, secret, ResendSettings.SINGLE);
    }
}
