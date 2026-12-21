// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.libreoutbox.common.config.TestProperties;
import com.libreoutbox.common.links.EmailLinkDefaults;
import com.libreoutbox.common.links.EmailLinkTemplates;
import com.libreoutbox.common.links.WorkspaceEmailLinks;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.messaging.config.MessagingProperties;
import com.libreoutbox.messaging.engine.LinkTracker;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.model.MessageOrigin;
import com.libreoutbox.messaging.model.TrackingMode;
import com.libreoutbox.messaging.service.MessageContentBuilder.BuiltEmail;
import com.libreoutbox.templates.model.RenderedEmail;
import com.libreoutbox.templates.model.TemplateCategory;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class MessageContentBuilderTest {
    private static final String HTML =
            "<p><a href=\"https://example.com/offer\">Offer</a>"
                    + " <a href=\"http://localhost:3000/api/u/preview\">Unsubscribe</a></p>";
    private static final MessageTokens TOKENS = MessageTokens.generate();

    private final WorkspaceEmailLinks urls =
            new WorkspaceEmailLinks(
                    new EmailLinkDefaults(TestProperties.defaults()), EmailLinkTemplates.NONE);

    @ParameterizedTest
    @EnumSource(value = MessageOrigin.class, names = "TEST", mode = EnumSource.Mode.EXCLUDE)
    void given_marketingEmailTrackedByLibreOutbox_when_build_then_linksPixelAndHeaderAreTracked(
            MessageOrigin origin) {
        // GIVEN
        MessageContentBuilder builder = builder(false);
        Message message = message(TemplateCategory.MARKETING, origin, TrackingMode.LIBREOUTBOX);

        // WHEN
        BuiltEmail built =
                builder.build(
                                email(TemplateCategory.MARKETING),
                                message,
                                TOKENS,
                                urls,
                                builder.unsubscribeLinks(message, TOKENS, urls, Map.of())
                                        .orElseThrow())
                        .orElseThrow();

        // THEN
        assertThat(built.html())
                .contains(urls.click(TOKENS.tracking(), 0))
                .contains(urls.open(TOKENS.tracking()))
                .doesNotContain("https://example.com/offer");
        assertThat(built.content().links()).containsExactly("https://example.com/offer");
        assertThat(built.listUnsubscribeUrl())
                .isEqualTo(urls.oneClickUnsubscribe(TOKENS.unsubscribe()));
    }

    @ParameterizedTest
    @EnumSource(TemplateCategory.class)
    void given_testCopy_when_build_then_nothingIsTrackedAndNoListUnsubscribeHeader(
            TemplateCategory category) {
        // GIVEN
        MessageContentBuilder builder = builder(true);

        Message message = message(category, MessageOrigin.TEST, TrackingMode.NONE);

        // WHEN
        BuiltEmail built =
                builder.build(
                                email(category),
                                message,
                                TOKENS,
                                urls,
                                builder.unsubscribeLinks(message, TOKENS, urls, Map.of())
                                        .orElseThrow())
                        .orElseThrow();

        // THEN
        assertThat(built.html()).isEqualTo(HTML);
        assertThat(built.content().links()).isEmpty();
        assertThat(built.listUnsubscribeUrl()).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = TrackingMode.class, names = "LIBREOUTBOX", mode = EnumSource.Mode.EXCLUDE)
    void given_transactionalEmailNotTrackedByLibreOutbox_when_build_then_htmlIsUnchanged(
            TrackingMode mode) {
        // GIVEN
        MessageContentBuilder builder = builder(false);
        Message message = message(TemplateCategory.TRANSACTIONAL, MessageOrigin.API, mode);

        // WHEN
        BuiltEmail built =
                builder.build(
                                email(TemplateCategory.TRANSACTIONAL),
                                message,
                                TOKENS,
                                urls,
                                builder.unsubscribeLinks(message, TOKENS, urls, Map.of())
                                        .orElseThrow())
                        .orElseThrow();

        // THEN
        assertThat(built.html()).isEqualTo(HTML);
        assertThat(built.content().links()).isEmpty();
        assertThat(built.listUnsubscribeUrl()).isNull();
    }

    @Test
    void given_transactionalEmailWithLibreOutboxOpenTracking_when_build_then_onlyPixelIsAdded() {
        // GIVEN
        MessageContentBuilder builder = builder(false);
        Message message =
                MessagingFixtures.queuedMessage(TemplateCategory.TRANSACTIONAL, MessageOrigin.API);
        message.useTracking(TrackingMode.LIBREOUTBOX, TrackingMode.NONE);

        // WHEN
        BuiltEmail built =
                builder.build(
                                email(TemplateCategory.TRANSACTIONAL),
                                message,
                                TOKENS,
                                urls,
                                builder.unsubscribeLinks(message, TOKENS, urls, Map.of())
                                        .orElseThrow())
                        .orElseThrow();

        // THEN
        assertThat(built.html())
                .contains(urls.open(TOKENS.tracking()))
                .contains("https://example.com/offer")
                .doesNotContain(urls.click(TOKENS.tracking(), 0));
        assertThat(built.content().links()).isEmpty();
    }

    @Test
    void given_transactionalEmailWithLibreOutboxClickTracking_when_build_then_linksAreRewritten() {
        // GIVEN
        MessageContentBuilder builder = builder(false);
        Message message =
                MessagingFixtures.queuedMessage(TemplateCategory.TRANSACTIONAL, MessageOrigin.API);
        message.useTracking(TrackingMode.PROVIDER, TrackingMode.LIBREOUTBOX);

        // WHEN
        BuiltEmail built =
                builder.build(
                                email(TemplateCategory.TRANSACTIONAL),
                                message,
                                TOKENS,
                                urls,
                                builder.unsubscribeLinks(message, TOKENS, urls, Map.of())
                                        .orElseThrow())
                        .orElseThrow();

        // THEN
        assertThat(built.html())
                .contains(urls.click(TOKENS.tracking(), 0))
                .doesNotContain(urls.open(TOKENS.tracking()));
        assertThat(built.content().links()).containsExactly("https://example.com/offer");
    }

    @Test
    void given_origins_when_unsubscribeUrl_then_testCopiesGetTheInertPlaceholder() {
        // GIVEN
        MessageContentBuilder builder = builder(false);

        // WHEN
        String test =
                builder.unsubscribeLinks(
                                message(
                                        TemplateCategory.MARKETING,
                                        MessageOrigin.TEST,
                                        TrackingMode.NONE),
                                TOKENS,
                                urls,
                                Map.of())
                        .orElseThrow()
                        .body();
        String campaign =
                builder.unsubscribeLinks(
                                message(
                                        TemplateCategory.MARKETING,
                                        MessageOrigin.CAMPAIGN,
                                        TrackingMode.NONE),
                                TOKENS,
                                urls,
                                Map.of())
                        .orElseThrow()
                        .body();

        // THEN
        assertThat(test).isEqualTo("http://localhost:3000/api/u/preview");
        assertThat(campaign).isEqualTo(urls.unsubscribe(TOKENS.unsubscribe()));
    }

    @Test
    void given_workspaceTemplates_when_build_then_headerBodyPixelAndClicksUseThem() {
        // GIVEN
        WorkspaceEmailLinks templated =
                new WorkspaceEmailLinks(
                        new EmailLinkDefaults(TestProperties.defaults()),
                        new EmailLinkTemplates(
                                "https://api.example1.com/one-click?token={token}",
                                "https://links.example1.com/unsubscribe?token={token}",
                                "https://links.example1.com/o/{token}",
                                "https://links.example1.com/c/{token}/{index}",
                                null));
        MessageContentBuilder builder = builder(false);
        Message message =
                message(
                        TemplateCategory.MARKETING,
                        MessageOrigin.CAMPAIGN,
                        TrackingMode.LIBREOUTBOX);

        // WHEN
        BuiltEmail built =
                builder.build(
                                email(TemplateCategory.MARKETING),
                                message,
                                TOKENS,
                                templated,
                                builder.unsubscribeLinks(message, TOKENS, templated, Map.of())
                                        .orElseThrow())
                        .orElseThrow();
        String body =
                builder.unsubscribeLinks(message, TOKENS, templated, Map.of()).orElseThrow().body();

        // THEN
        assertThat(built.listUnsubscribeUrl())
                .isEqualTo("https://api.example1.com/one-click?token=" + TOKENS.unsubscribe());
        assertThat(body)
                .isEqualTo("https://links.example1.com/unsubscribe?token=" + TOKENS.unsubscribe());
        assertThat(built.html())
                .contains("https://links.example1.com/c/" + TOKENS.tracking() + "/0")
                .contains("https://links.example1.com/o/" + TOKENS.tracking())
                .doesNotContain("localhost:3000/api/t/");
    }

    @Test
    void
            given_externalUnsubscribe_when_resolving_then_testCopiesAreInertAndMissingValuesBlockMarketingOnly() {
        // GIVEN
        var links =
                new WorkspaceEmailLinks(
                        new EmailLinkDefaults(TestProperties.defaults()),
                        new EmailLinkTemplates(
                                "https://example.com/u/{contact.attributes.preferenceKey}",
                                null,
                                null,
                                null,
                                null));
        var builder = builder(false);
        var campaign =
                message(TemplateCategory.MARKETING, MessageOrigin.CAMPAIGN, TrackingMode.NONE);
        var preview = message(TemplateCategory.MARKETING, MessageOrigin.TEST, TrackingMode.NONE);

        // WHEN
        var testLinks =
                builder.unsubscribeLinks(preview, TOKENS, links, Map.of("preferenceKey", "real"))
                        .orElseThrow();
        var live =
                builder.unsubscribeLinks(campaign, TOKENS, links, Map.of("preferenceKey", "a+b/?"))
                        .orElseThrow();

        // THEN
        assertThat(testLinks.body()).isEqualTo("https://example.com/u/preview");
        assertThat(testLinks.header()).isNull();
        assertThat(live.body())
                .isEqualTo("https://example.com/u/a%2Bb%2F%3F")
                .isEqualTo(live.header());
        assertThat(links.isOwn(live.body())).isTrue();
        for (Object invalid :
                java.util.List.of(
                        "",
                        ".",
                        "..",
                        "preview",
                        "  ",
                        12,
                        "a".repeat(257),
                        "é".repeat(43),
                        "a\nb")) {
            assertThat(
                            builder.unsubscribeLinks(
                                    campaign, TOKENS, links, Map.of("preferenceKey", invalid)))
                    .isEmpty();
        }
        var transactional =
                message(TemplateCategory.TRANSACTIONAL, MessageOrigin.API, TrackingMode.NONE);
        assertThat(builder.unsubscribeLinks(transactional, TOKENS, links, Map.of())).isPresent();
    }

    @Test
    void given_transactionalListUnsubscribeAndMissingAttribute_when_resolving_then_bestEffort() {
        // GIVEN
        var links =
                new WorkspaceEmailLinks(
                        new EmailLinkDefaults(TestProperties.defaults()),
                        new EmailLinkTemplates(
                                "https://example.com/p/{contact.attributes.prefs}?r={token}",
                                null,
                                null,
                                null,
                                null));
        var builder = builder(true);
        var transactional =
                message(TemplateCategory.TRANSACTIONAL, MessageOrigin.API, TrackingMode.NONE);
        var marketing =
                message(TemplateCategory.MARKETING, MessageOrigin.CAMPAIGN, TrackingMode.NONE);

        // WHEN
        var missing = builder.unsubscribeLinks(transactional, TOKENS, links, Map.of());
        var present =
                builder.unsubscribeLinks(transactional, TOKENS, links, Map.of("prefs", "p-1"));
        var blocked = builder.unsubscribeLinks(marketing, TOKENS, links, Map.of());

        // THEN
        assertThat(missing)
                .hasValueSatisfying(resolved -> {
                    assertThat(resolved.body()).isEmpty();
                    assertThat(resolved.header()).isNull();
                });
        assertThat(present)
                .hasValueSatisfying(resolved -> {
                    assertThat(resolved.body()).startsWith("https://example.com/p/p-1?r=");
                    assertThat(resolved.header()).isEqualTo(resolved.body());
                });
        assertThat(blocked).isEmpty();
    }

    private MessageContentBuilder builder(boolean transactionalListUnsubscribe) {
        MessagingProperties properties =
                new MessagingProperties(
                        true, true, transactionalListUnsubscribe, 200, Duration.ofHours(1), 500);

        return new MessageContentBuilder(
                mock(ContactService.class), new LinkTracker(properties), properties);
    }

    private static Message message(
            TemplateCategory category, MessageOrigin origin, TrackingMode mode) {
        Message message = MessagingFixtures.queuedMessage(category, origin);
        message.useTracking(mode, mode);

        return message;
    }

    private static RenderedEmail email(TemplateCategory category) {
        return new RenderedEmail(
                UUID.randomUUID(), UUID.randomUUID(), 1, category, "Subject", HTML, "Text");
    }
}
