// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.libreoutbox.messaging.model.DeliveryPriority;
import com.libreoutbox.messaging.model.EnqueueCommand;
import com.libreoutbox.messaging.model.MessageOrigin;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RequestHashesTest {
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID CONTACT = UUID.randomUUID();

    @Test
    void given_sameDataInDifferentKeyOrder_when_hash_then_hashesAreEqual() {
        // GIVEN
        Map<String, Object> first = new LinkedHashMap<>();
        first.put("a", 1);
        first.put("b", Map.of("y", 2, "x", List.of(Map.of("q", 1, "p", 2))));
        Map<String, Object> second = new LinkedHashMap<>();
        second.put("b", Map.of("x", List.of(Map.of("p", 2, "q", 1)), "y", 2));
        second.put("a", 1);

        // WHEN
        String left = RequestHashes.of(command(first, "welcome"));
        String right = RequestHashes.of(command(second, "welcome"));

        // THEN
        assertThat(left).isEqualTo(right).hasSize(64);
    }

    @Test
    void given_differentData_when_hash_then_hashesDiffer() {
        // WHEN
        String left = RequestHashes.of(command(Map.of("a", 1), "welcome"));
        String right = RequestHashes.of(command(Map.of("a", 2), "welcome"));
        String otherTemplate = RequestHashes.of(command(Map.of("a", 1), "other"));

        // THEN
        assertThat(left).isNotEqualTo(right).isNotEqualTo(otherTemplate);
    }

    @ParameterizedTest
    @ValueSource(strings = {"contact", "data", "workspace", "unsubscribeUrl"})
    void given_reservedVariable_when_buildCommand_then_rejected(String name) {
        // WHEN
        IllegalArgumentException failure =
                catchThrowableOfType(
                        IllegalArgumentException.class,
                        () ->
                                EnqueueCommand.builder()
                                        .workspaceId(WORKSPACE)
                                        .contactId(CONTACT)
                                        .templateKey("welcome")
                                        .origin(MessageOrigin.SEQUENCE)
                                        .variables(Map.of(name, "x"))
                                        .build());

        // THEN
        assertThat(failure).hasMessageContaining(name);
    }

    @Test
    void given_minimalCommand_when_build_then_defaultsApplyAndToStringHidesData() {
        // WHEN
        EnqueueCommand command = command(Map.of("secret", "value"), "welcome");

        // THEN
        assertThat(command.priority()).isEqualTo(DeliveryPriority.STANDARD);
        assertThat(command.variables()).isEmpty();
        assertThat(command.toString()).doesNotContain("secret");
    }

    @ParameterizedTest
    @ValueSource(strings = {" ", ""})
    void given_blankIdempotencyKey_when_build_then_rejected(String key) {
        // WHEN
        IllegalArgumentException failure =
                catchThrowableOfType(
                        IllegalArgumentException.class,
                        () ->
                                EnqueueCommand.builder()
                                        .workspaceId(WORKSPACE)
                                        .contactId(CONTACT)
                                        .templateKey("welcome")
                                        .origin(MessageOrigin.SEQUENCE)
                                        .idempotencyKey(key)
                                        .build());

        // THEN
        assertThat(failure).isNotNull();
    }

    @Test
    void given_tooLongOriginRef_when_build_then_rejected() {
        // WHEN
        IllegalArgumentException failure =
                catchThrowableOfType(
                        IllegalArgumentException.class,
                        () ->
                                EnqueueCommand.builder()
                                        .workspaceId(WORKSPACE)
                                        .contactId(CONTACT)
                                        .templateKey("welcome")
                                        .origin(MessageOrigin.SEQUENCE)
                                        .originRef("r".repeat(201))
                                        .build());

        // THEN
        assertThat(failure).hasMessageContaining("originRef");
    }

    @Test
    void given_tokens_when_generate_then_wellFormedDistinctAndHidden() {
        // WHEN
        MessageTokens tokens = MessageTokens.generate();

        // THEN
        assertThat(MessageTokens.isWellFormed(tokens.tracking())).isTrue();
        assertThat(MessageTokens.isWellFormed(tokens.unsubscribe())).isTrue();
        assertThat(tokens.tracking()).isNotEqualTo(tokens.unsubscribe());
        assertThat(MessageTokens.hash(tokens.tracking())).hasSize(64);
        assertThat(tokens.toString()).doesNotContain(tokens.tracking());
        assertThat(MessageTokens.isWellFormed(null)).isFalse();
        assertThat(MessageTokens.isWellFormed("short")).isFalse();
        assertThat(MessageTokens.isWellFormed("+".repeat(43))).isFalse();
    }

    private static EnqueueCommand command(Map<String, Object> data, String template) {
        return EnqueueCommand.builder()
                .workspaceId(WORKSPACE)
                .contactId(CONTACT)
                .templateKey(template)
                .data(data)
                .origin(MessageOrigin.API)
                .build();
    }
}
