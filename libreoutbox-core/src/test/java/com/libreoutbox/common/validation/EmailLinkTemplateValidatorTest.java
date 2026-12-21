// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.tuple;

import com.libreoutbox.common.api.dto.FieldErrorResponse;
import com.libreoutbox.common.config.TestProperties;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.links.EmailLink;
import com.libreoutbox.common.validation.EmailLinkTemplateValidator.Problem;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class EmailLinkTemplateValidatorTest {

    @ParameterizedTest
    @EnumSource(EmailLink.class)
    void given_messageReference_when_validating_then_onlyUnsubscribeLinksAllowIt(EmailLink link) {
        // GIVEN
        String template =
                "https://example.org/{message.id}/{token}" + (link.indexed() ? "/{index}" : "");

        // WHEN
        var result = EmailLinkTemplateValidator.check(link, template, false);

        // THEN
        assertThat(result.isEmpty())
                .isEqualTo(
                        link == EmailLink.UNSUBSCRIBE || link == EmailLink.ONE_CLICK_UNSUBSCRIBE);
    }

    @ParameterizedTest
    @EnumSource(EmailLink.class)
    void given_attribute_when_validating_then_onlyUnsubscribeLinksAllowIt(EmailLink link) {
        // GIVEN
        String template = "https://example.com/u/{contact.attributes.key_2-x}";

        // WHEN
        var result = EmailLinkTemplateValidator.check(link, template, false);

        // THEN
        assertThat(result.isEmpty())
                .isEqualTo(
                        link == EmailLink.UNSUBSCRIBE || link == EmailLink.ONE_CLICK_UNSUBSCRIBE);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "https://example.org/u/{message.id} | PLACEHOLDER_MISSING",
                "https://example.org/u/{token}/{message.id}/{message.id} | PLACEHOLDER_DUPLICATE",
                "https://{message.id}.example.org/u/{token} | PLACEHOLDER_IN_HOST",
                "https://example.org/u/{token}#{message.id} | INVALID",
                "https://example.org/u/{token}/{messageXid} | PLACEHOLDER_UNKNOWN",
                "https://example.org/u/{tok{message.id}en} | PLACEHOLDER_UNKNOWN",
                "https://{contact.attributes.key}.example.com/u | PLACEHOLDER_IN_HOST",
                "https://example.com/{contact.attributes.key}/{contact.attributes.other}"
                        + " | PLACEHOLDER_DUPLICATE",
                "https://example.com/{contact.attributes.key}/{contact.attributes.key}"
                        + " | PLACEHOLDER_DUPLICATE",
                "https://example.com/{contact.attributes.key}/{token}/{token}"
                        + " | PLACEHOLDER_DUPLICATE",
                "https://example.com/{contact.attributes.key}?i={index} | PLACEHOLDER_UNKNOWN",
                "https://example.com/{contact.attributes.key.nested} | PLACEHOLDER_UNKNOWN",
                "https://example.com/{contact.attributes.} | PLACEHOLDER_UNKNOWN",
                "https://example.com/{contact.attributes.key}#{token} | INVALID"
            })
    void given_invalidAttribute_when_validating_then_rejected(String template, String code) {
        // WHEN
        var result = EmailLinkTemplateValidator.check(EmailLink.UNSUBSCRIBE, template, false);

        // THEN
        assertThat(result).map(Problem::code).contains(code);
    }

    @ParameterizedTest
    @CsvSource({
        "https://api.example.org/email/preferences/{contact.attributes.emailPreferencesToken}"
                + "/unsubscribe?emailReference={token}, UNSUBSCRIBE",
        "https://example.org/u/{contact.attributes.key}?ref={message.id}, UNSUBSCRIBE",
        "https://example.org/u/{contact.attributes.key}/{message.id}?t={token}, ONE_CLICK_UNSUBSCRIBE",
        "https://example.com/u/{token}?k={contact.attributes.key}, ONE_CLICK_UNSUBSCRIBE",
        "https://example.com/u/{contact.attributes.key}, ONE_CLICK_UNSUBSCRIBE"
    })
    void given_attributeAndToken_when_check_then_noProblem(String template, EmailLink link) {
        // WHEN
        Optional<Problem> problem = EmailLinkTemplateValidator.check(link, template, false);

        // THEN
        assertThat(problem).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(
            value = EmailLink.class,
            names = {"UNSUBSCRIBE", "ONE_CLICK_UNSUBSCRIBE"},
            mode = EnumSource.Mode.EXCLUDE)
    void given_attributeAndTokenOnOtherLink_when_check_then_unknownPlaceholder(EmailLink link) {
        // WHEN
        Optional<Problem> problem =
                EmailLinkTemplateValidator.check(
                        link,
                        "https://example.com/x/{token}/{index}?k={contact.attributes.key}",
                        false);

        // THEN
        assertThat(problem)
                .map(Problem::code)
                .contains(EmailLinkTemplateValidator.PLACEHOLDER_UNKNOWN);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://links.example.com/u/{token}",
                "https://api.example.com/one-click-unsubscribe?token={token}",
                "https://example.com/a/{token}/b?x=1&y=2",
                "https://example.com:8443/{token}",
                "HTTPS://Example.COM/{token}",
                "https://[2001:db8::1]/{token}",
                "https://example.com/?token={token}&utm=mail"
            })
    void given_validTokenTemplate_when_check_then_noProblem(String template) {
        // WHEN
        Optional<Problem> problem =
                EmailLinkTemplateValidator.check(EmailLink.UNSUBSCRIBE, template, false);

        // THEN
        assertThat(problem).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://links.example.com/c/{token}/{index}",
                "https://links.example.com/c?i={index}&t={token}",
                "https://links.example.com/c/{token}?i={index}"
            })
    void given_validClickTemplate_when_check_then_noProblem(String template) {
        // WHEN
        Optional<Problem> problem =
                EmailLinkTemplateValidator.check(EmailLink.CLICK_TRACKING, template, false);

        // THEN
        assertThat(problem).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "https://example.com/u | PLACEHOLDER_MISSING",
                "https://example.com/u/{Token} | PLACEHOLDER_UNKNOWN",
                "https://example.com/u/{token}/{token} | PLACEHOLDER_DUPLICATE",
                "https://example.com/u/{token}?i={index} | PLACEHOLDER_UNKNOWN",
                "https://example.com/u/{token}?x={contact} | PLACEHOLDER_UNKNOWN",
                "https://example.com/u/{token}?x={ | PLACEHOLDER_UNKNOWN",
                "https://example.com/u/{token}} | PLACEHOLDER_UNKNOWN",
                "https://{token}.example.com/u | PLACEHOLDER_IN_HOST",
                "https://example.com:{token}/u | PLACEHOLDER_IN_HOST",
                "https://{token}@example.com/u | PLACEHOLDER_IN_HOST",
                "https://example.com/u/{token}#top | INVALID",
                "https://example.com/u#{token} | INVALID",
                "https://user:secret@example.com/u/{token} | INVALID",
                "https:///u/{token} | INVALID",
                "/api/u/{token} | INVALID",
                "links.example.com/u/{token} | INVALID",
                "mailto:unsubscribe@example.com?subject={token} | INVALID",
                "ftp://example.com/u/{token} | INSECURE_URL",
                "javascript://example.com/{token} | INSECURE_URL",
                "http://links.example.com/u/{token} | INSECURE_URL",
                "http://10.0.0.5/u/{token} | INSECURE_URL",
                "https://exa mple.com/u/{token} | INVALID",
                "https://example.com/u/{token}>,<https://evil.example | INVALID",
                "https://example.com/ü/{token} | INVALID",
                "https://example.com/u/{token}%zz | INVALID"
            })
    void given_invalidTemplate_when_check_then_problemCode(String template, String code) {
        // WHEN
        Optional<Problem> problem =
                EmailLinkTemplateValidator.check(EmailLink.UNSUBSCRIBE, template, false);

        // THEN
        assertThat(problem).map(Problem::code).contains(code);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "https://example.com/c/{token} | PLACEHOLDER_MISSING",
                "https://example.com/c/{index} | PLACEHOLDER_MISSING",
                "https://example.com/c/{token}/{index}/{index} | PLACEHOLDER_DUPLICATE",
                "https://{index}.example.com/c/{token} | PLACEHOLDER_IN_HOST"
            })
    void given_invalidClickTemplate_when_check_then_problemCode(String template, String code) {
        // WHEN
        Optional<Problem> problem =
                EmailLinkTemplateValidator.check(EmailLink.CLICK_TRACKING, template, false);

        // THEN
        assertThat(problem).map(Problem::code).contains(code);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://example.com/u/{token}\r\nBcc: victim@example.com",
                "https://example.com/u/{token}\n",
                "https://example.com/u/\r{token}",
                "https://example.com/u/{token}\t",
                "https://example.com/u/{token}\u0000"
            })
    void given_lineBreaksOrControlCharacters_when_check_then_invalid(String template) {
        // WHEN
        Optional<Problem> problem =
                EmailLinkTemplateValidator.check(EmailLink.ONE_CLICK_UNSUBSCRIBE, template, true);

        // THEN
        assertThat(problem).map(Problem::code).contains(EmailLinkTemplateValidator.INVALID);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://localhost/u/{token}",
                "http://localhost:8080/u/{token}",
                "http://app.localhost/u/{token}",
                "http://127.0.0.1:3000/u/{token}",
                "http://127.10.0.1/u/{token}",
                "http://[::1]:8080/u/{token}",
                "http://[0:0:0:0:0:0:0:1]/u/{token}"
            })
    void given_httpLoopback_when_checkWithoutPrivateNetworks_then_allowed(String template) {
        // WHEN
        Optional<Problem> problem =
                EmailLinkTemplateValidator.check(EmailLink.UNSUBSCRIBE, template, false);

        // THEN
        assertThat(problem).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://links.example.com/u/{token}",
                "http://10.0.0.5/u/{token}",
                "http://localhost.example.com/u/{token}"
            })
    void given_httpNonLoopback_when_checkWithPrivateNetworks_then_allowed(String template) {
        // WHEN
        Optional<Problem> allowed =
                EmailLinkTemplateValidator.check(EmailLink.UNSUBSCRIBE, template, true);
        Optional<Problem> strict =
                EmailLinkTemplateValidator.check(EmailLink.UNSUBSCRIBE, template, false);

        // THEN
        assertThat(allowed).isEmpty();
        assertThat(strict).map(Problem::code).contains(EmailLinkTemplateValidator.INSECURE_URL);
    }

    @Test
    void given_lengthBoundary_when_check_then_atMostFiveHundredCharacters() {
        // GIVEN
        String prefix = "https://example.com/u/{token}?p=";
        String longest =
                prefix + "a".repeat(EmailLinkTemplateValidator.MAX_LENGTH - prefix.length());
        String tooLong = longest + "a";

        // WHEN
        Optional<Problem> atLimit =
                EmailLinkTemplateValidator.check(EmailLink.UNSUBSCRIBE, longest, false);
        Optional<Problem> overLimit =
                EmailLinkTemplateValidator.check(EmailLink.UNSUBSCRIBE, tooLong, false);

        // THEN
        assertThat(longest).hasSize(EmailLinkTemplateValidator.MAX_LENGTH);
        assertThat(atLimit).isEmpty();
        assertThat(overLimit).map(Problem::code).contains(EmailLinkTemplateValidator.LENGTH);
    }

    @ParameterizedTest
    @EnumSource(value = EmailLink.class, names = "CLICK_TRACKING", mode = EnumSource.Mode.EXCLUDE)
    void given_tokenLink_when_checkDefaultShape_then_onlyTokenIsNeeded(EmailLink link) {
        // WHEN
        Optional<Problem> problem =
                EmailLinkTemplateValidator.check(link, "https://example.com/x/{token}", false);

        // THEN
        assertThat(problem).isEmpty();
    }

    @Test
    void given_invalidTemplates_when_validate_then_oneFieldErrorPerTemplate() {
        // GIVEN
        EmailLinkTemplateValidator validator =
                new EmailLinkTemplateValidator(TestProperties.defaults());
        Map<EmailLink, String> templates = new EnumMap<>(EmailLink.class);
        templates.put(EmailLink.UNSUBSCRIBE, "https://example.com/u");
        templates.put(EmailLink.OPEN_TRACKING, "https://example.com/o/{token}");
        templates.put(EmailLink.CLICK_TRACKING, "https://{token}.example.com/c/{index}");

        // WHEN
        ApiException exception =
                catchThrowableOfType(
                        ApiException.class, () -> validator.validate(templates, "links."));

        // THEN
        assertThat(exception.code()).isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThat(exception.fieldErrors())
                .extracting(FieldErrorResponse::field, FieldErrorResponse::code)
                .containsExactly(
                        tuple(
                                "links.unsubscribeUrl",
                                EmailLinkTemplateValidator.PLACEHOLDER_MISSING),
                        tuple(
                                "links.clickTrackingUrl",
                                EmailLinkTemplateValidator.PLACEHOLDER_IN_HOST));
    }

    @Test
    void given_validTemplates_when_validate_then_noException() {
        // GIVEN
        EmailLinkTemplateValidator validator =
                new EmailLinkTemplateValidator(TestProperties.defaults());

        // WHEN
        // THEN
        validator.validate(
                Map.of(EmailLink.PROVIDER_FEEDBACK, "https://example.com/f/{token}"), "links.");
    }
}
