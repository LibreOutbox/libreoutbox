// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.policy;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.model.ContactStatus;
import com.libreoutbox.templates.model.TemplateCategory;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class PolicyTest {

    @ParameterizedTest
    @CsvSource({
        "TRANSACTIONAL, true, ACTIVE, false, ",
        "MARKETING, true, ACTIVE, false, ",
        "TRANSACTIONAL, false, UNSUBSCRIBED, false, ",
        "MARKETING, false, UNSUBSCRIBED, false, UNSUBSCRIBED",
        "TRANSACTIONAL, true, ACTIVE, true, SUPPRESSED_ADDRESS",
        "MARKETING, false, UNSUBSCRIBED, true, SUPPRESSED_ADDRESS",
        "TRANSACTIONAL, true, BOUNCED, false, SUPPRESSED_ADDRESS",
        "TRANSACTIONAL, false, COMPLAINED, false, SUPPRESSED_ADDRESS"
    })
    void given_categoryConsentAndSuppression_when_blockingReason_then_expectedDecision(
            TemplateCategory category,
            boolean subscribed,
            ContactStatus status,
            boolean suppressed,
            String expected) {
        // GIVEN
        ContactSnapshot contact =
                new ContactSnapshot(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        "ada@example.com",
                        null,
                        subscribed,
                        status,
                        Map.of(),
                        Instant.EPOCH,
                        Instant.EPOCH);

        // WHEN
        Optional<String> reason = SendConsentPolicy.blockingReason(category, contact, suppressed);

        // THEN
        assertThat(reason).isEqualTo(Optional.ofNullable(expected));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Mozilla/5.0",
                " mozilla/5.0 ",
                "Mozilla/5.0 (Windows NT 5.1; rv:11.0) Gecko Firefox/11.0 (via ggpht.com GoogleImageProxy)",
                "YahooMailProxy; https://help.yahoo.com/kb/yahoo-mail-proxy-SLN28749.html"
            })
    void given_privacyProxyUserAgent_when_isAutomated_then_true(String userAgent) {
        // WHEN
        boolean automated = PrivacyProxyPolicy.isAutomated(userAgent);

        // THEN
        assertThat(automated).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
            strings = {
                "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15",
                "Thunderbird/128.0"
            })
    void given_personUserAgent_when_isAutomated_then_false(String userAgent) {
        // WHEN
        boolean automated = PrivacyProxyPolicy.isAutomated(userAgent);

        // THEN
        assertThat(automated).isFalse();
    }

    @ParameterizedTest
    @CsvSource(
            value = {
                "https://example.com/a/b?token=secret#frag | https://example.com/a/b",
                "HTTP://user:pass@Example.com:8080/x | http://Example.com:8080/x",
                "https://example.com | https://example.com",
                "mailto:a@example.com | ",
                "/relative | ",
                "https://exa mple.com | ",
                "ftp://example.com/file | "
            },
            delimiter = '|')
    void given_url_when_redact_then_queryFragmentAndCredentialsAreDropped(
            String url, String expected) {
        // WHEN
        String redacted = UrlRedaction.redact(url);

        // THEN
        assertThat(redacted).isEqualTo(expected);
    }

    @ParameterizedTest
    @NullAndEmptySource
    void given_missingUrl_when_redact_then_null(String url) {
        // WHEN
        String redacted = UrlRedaction.redact(url);

        // THEN
        assertThat(redacted).isNull();
    }

    @ParameterizedTest
    @ValueSource(ints = {UrlRedaction.MAX_LENGTH, UrlRedaction.MAX_LENGTH + 500})
    void given_longUrl_when_redact_then_truncatedToMaximum(int pathLength) {
        // GIVEN
        String url = "https://example.com/" + "p".repeat(pathLength);

        // WHEN
        String redacted = UrlRedaction.redact(url);

        // THEN
        assertThat(redacted).hasSize(UrlRedaction.MAX_LENGTH).startsWith("https://example.com/p");
    }
}
