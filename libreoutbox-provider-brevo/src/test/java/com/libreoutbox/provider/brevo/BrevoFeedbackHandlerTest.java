// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.brevo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.libreoutbox.provider.api.BounceType;
import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.FeedbackEvent;
import com.libreoutbox.provider.api.FeedbackRejectedException;
import com.libreoutbox.provider.api.FeedbackType;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class BrevoFeedbackHandlerTest {
    private static final String REFERENCE = "0f8b3a52-6d0e-4a52-9d8e-1f2a3b4c5d6e";

    private final BrevoFeedbackHandler handler = new BrevoFeedbackHandler();
    private final EmailConnection open = BrevoTestSupport.connection("k", null, false);

    @ParameterizedTest
    @CsvSource({
        "delivered, DELIVERED, , false",
        "deferred, DEFERRED, , false",
        "soft_bounce, BOUNCED, SOFT, false",
        "hard_bounce, BOUNCED, HARD, false",
        "invalid_email, BOUNCED, HARD, false",
        "blocked, BOUNCED, HARD, false",
        "spam, COMPLAINED, , false",
        "opened, OPENED, , false",
        "proxy_open, OPENED, , true",
        "unsubscribed, UNSUBSCRIBED, , false"
    })
    void given_brevoEvent_when_parse_then_normalized(
            String name, FeedbackType type, BounceType bounce, boolean automated) throws Exception {
        // GIVEN
        var request = BrevoTestSupport.webhook(null, BrevoTestSupport.event(name, REFERENCE, ""));

        // WHEN
        List<FeedbackEvent> events = handler.parse(open, request);

        // THEN
        assertThat(events)
                .singleElement()
                .satisfies(event -> {
                    assertThat(event.type()).isEqualTo(type);
                    assertThat(event.bounceType()).isEqualTo(bounce);
                    assertThat(event.automated()).isEqualTo(automated);
                    assertThat(event.reference()).isEqualTo(REFERENCE);
                    assertThat(event.providerMessageId()).isEqualTo("<abc@smtp-relay.mailin.fr>");
                    assertThat(event.occurredAt()).isEqualTo(Instant.ofEpochSecond(1764324930));
                    assertThat(event.providerEvent()).isEqualTo(name);
                });
    }

    @Test
    void given_clickWithLinkAndStringTimestamp_when_parse_then_urlAndTimeKept() throws Exception {
        // GIVEN
        String body =
                "{\"event\":\"click\",\"link\":\"https://example.org/x\",\"ts\":\"1764324931\","
                        + "\"x-mailin-custom\":\"other:1|libreoutbox-message-id:"
                        + REFERENCE
                        + "\"}";

        // WHEN
        List<FeedbackEvent> events = handler.parse(open, BrevoTestSupport.webhook(null, body));

        // THEN
        assertThat(events)
                .singleElement()
                .satisfies(event -> {
                    assertThat(event.url()).isEqualTo("https://example.org/x");
                    assertThat(event.occurredAt()).isEqualTo(Instant.ofEpochSecond(1764324931));
                    assertThat(event.providerMessageId()).isNull();
                });
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"event\":\"unique_opened\",\"message-id\":\"<a@b>\"}",
                "{\"event\":\"delivered\"}",
                "{\"event\":\"delivered\",\"X-Mailin-custom\":\"libreoutbox-message-id:not-a-uuid\"}",
                "{\"event\":\"delivered\",\"X-Mailin-custom\":\"something-else\"}",
                "{\"event\":\"delivered\",\"X-Mailin-custom\":42}",
                "{\"email\":\"ada@example.com\"}"
            })
    void given_eventWithoutMeaningOrCorrelation_when_parse_then_skipped(String body)
            throws Exception {
        // WHEN
        List<FeedbackEvent> events = handler.parse(open, BrevoTestSupport.webhook(null, body));

        // THEN
        assertThat(events).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"not json", "42", "[1, 2]", "\"text\""})
    void given_invalidBody_when_parse_then_malformed(String body) {
        // WHEN
        FeedbackRejectedException failure =
                catchThrowableOfType(
                        FeedbackRejectedException.class,
                        () -> handler.parse(open, BrevoTestSupport.webhook(null, body)));

        // THEN
        assertThat(failure.reason()).isEqualTo(FeedbackRejectedException.Reason.MALFORMED);
    }

    @Test
    void given_tokenConfiguredAndMissing_when_parse_then_unauthenticated() {
        // GIVEN
        EmailConnection secured =
                BrevoTestSupport.connection("k", BrevoTestSupport.WEBHOOK_TOKEN, false);

        // WHEN
        FeedbackRejectedException failure =
                catchThrowableOfType(
                        FeedbackRejectedException.class,
                        () ->
                                handler.parse(
                                        secured,
                                        BrevoTestSupport.webhook(
                                                null,
                                                BrevoTestSupport.event(
                                                        "delivered", REFERENCE, ""))));

        // THEN
        assertThat(failure.reason()).isEqualTo(FeedbackRejectedException.Reason.UNAUTHENTICATED);
    }

    @Test
    void given_sameEventWithKeysInAnotherOrder_when_canonical_then_identical() {
        // WHEN
        String first =
                BrevoFeedbackHandler.canonical(
                        Map.of("b", 1, "a", List.of(Map.of("y", 2, "x", 1))));
        String second =
                BrevoFeedbackHandler.canonical(
                        Map.of("a", List.of(Map.of("x", 1, "y", 2)), "b", 1));

        // THEN
        assertThat(first).isEqualTo(second).isEqualTo("{\"a\":[{\"x\":1,\"y\":2}],\"b\":1}");
    }
}
