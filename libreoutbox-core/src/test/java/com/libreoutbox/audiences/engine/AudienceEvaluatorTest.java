// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.engine;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.audiences.model.Eligibility;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.model.ContactStatus;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

class AudienceEvaluatorTest {
    private static final Map<String, Object> PRO =
            Map.of("path", "contact.attributes.plan", "op", "eq", "value", "pro");

    @ParameterizedTest
    @CsvSource({
        "pro, true, ACTIVE, false, ELIGIBLE",
        "free, true, ACTIVE, false, NOT_MATCHED",
        "pro, false, UNSUBSCRIBED, false, UNSUBSCRIBED",
        "pro, false, COMPLAINED, true, UNSUBSCRIBED",
        "pro, true, BOUNCED, true, SUPPRESSED",
        "pro, true, ACTIVE, true, SUPPRESSED",
        "pro, true, UNSUBSCRIBED, false, UNSUBSCRIBED"
    })
    void given_contactState_when_evaluate_then_classified(
            String plan,
            boolean subscribed,
            ContactStatus status,
            boolean suppressed,
            Eligibility expected) {
        // GIVEN
        ContactSnapshot contact = contact(Map.of("plan", plan), subscribed, status);

        // WHEN
        Eligibility eligibility =
                AudienceEvaluator.evaluate(PRO, contact, variables(contact), suppressed);

        // THEN
        assertThat(eligibility).isEqualTo(expected);
    }

    static Stream<Arguments> predicates() {
        return Stream.of(
                Arguments.of(Map.of(), true),
                Arguments.of(
                        Map.of(
                                "all",
                                List.of(
                                        Map.of(
                                                "path",
                                                "contact.attributes.age",
                                                "op",
                                                "gte",
                                                "value",
                                                18),
                                        Map.of(
                                                "path",
                                                "contact.email",
                                                "op",
                                                "contains",
                                                "value",
                                                "@example.com"))),
                        true),
                Arguments.of(
                        Map.of(
                                "not",
                                Map.of(
                                        "path",
                                        "contact.attributes.tags",
                                        "op",
                                        "contains",
                                        "value",
                                        "vip")),
                        false),
                Arguments.of(
                        Map.of(
                                "any",
                                List.of(
                                        Map.of(
                                                "path",
                                                "contact.attributes.missing",
                                                "op",
                                                "exists"),
                                        Map.of(
                                                "path",
                                                "contact.subscribed",
                                                "op",
                                                "eq",
                                                "value",
                                                true))),
                        true));
    }

    @ParameterizedTest
    @MethodSource("predicates")
    void given_predicate_when_evaluate_then_matchesContactVariables(
            Map<String, Object> predicate, boolean matches) {
        // GIVEN
        ContactSnapshot contact =
                contact(Map.of("age", 36, "tags", List.of("vip")), true, ContactStatus.ACTIVE);

        // WHEN
        Eligibility eligibility =
                AudienceEvaluator.evaluate(predicate, contact, variables(contact), false);

        // THEN
        assertThat(eligibility == Eligibility.ELIGIBLE).isEqualTo(matches);
    }

    private static ContactSnapshot contact(
            Map<String, Object> attributes, boolean subscribed, ContactStatus status) {
        return new ContactSnapshot(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "ada@example.com",
                null,
                subscribed,
                status,
                attributes,
                Instant.EPOCH,
                Instant.EPOCH);
    }

    private static Map<String, Object> variables(ContactSnapshot contact) {
        return Map.of(
                "email",
                contact.email(),
                "subscribed",
                contact.subscribed(),
                "status",
                contact.status().name(),
                "attributes",
                contact.attributes());
    }
}
