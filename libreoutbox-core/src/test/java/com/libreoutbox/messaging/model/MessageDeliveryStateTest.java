// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class MessageDeliveryStateTest {
    static Stream<Arguments> cases() {
        Set<MessageEventType> none = Set.of();

        return Stream.of(
                Arguments.of(MessageStatus.QUEUED, false, false, none, MessageDeliveryState.QUEUED),
                Arguments.of(MessageStatus.FAILED, false, false, none, MessageDeliveryState.FAILED),
                Arguments.of(
                        MessageStatus.SUPPRESSED,
                        false,
                        false,
                        none,
                        MessageDeliveryState.SUPPRESSED),
                Arguments.of(
                        MessageStatus.CANCELLED,
                        false,
                        false,
                        none,
                        MessageDeliveryState.CANCELLED),
                Arguments.of(MessageStatus.SENT, false, false, none, MessageDeliveryState.SENT),
                Arguments.of(
                        MessageStatus.SENT,
                        false,
                        false,
                        EnumSet.of(MessageEventType.DEFERRED),
                        MessageDeliveryState.DEFERRED),
                Arguments.of(
                        MessageStatus.SENT,
                        false,
                        false,
                        EnumSet.of(MessageEventType.DEFERRED, MessageEventType.DELIVERED),
                        MessageDeliveryState.DELIVERED),
                Arguments.of(
                        MessageStatus.SENT,
                        true,
                        false,
                        EnumSet.of(MessageEventType.DELIVERED),
                        MessageDeliveryState.OPENED),
                Arguments.of(MessageStatus.SENT, true, true, none, MessageDeliveryState.CLICKED),
                Arguments.of(
                        MessageStatus.SENT,
                        true,
                        true,
                        EnumSet.of(MessageEventType.BOUNCED),
                        MessageDeliveryState.BOUNCED),
                Arguments.of(
                        MessageStatus.SENT,
                        true,
                        false,
                        EnumSet.of(MessageEventType.BOUNCED, MessageEventType.COMPLAINED),
                        MessageDeliveryState.COMPLAINED));
    }

    @ParameterizedTest
    @MethodSource("cases")
    void given_statusAndFeedback_when_resolvingState_then_furthestStateIsReturned(
            MessageStatus status,
            boolean opened,
            boolean clicked,
            Set<MessageEventType> feedback,
            MessageDeliveryState expected) {
        // WHEN
        MessageDeliveryState state = MessageDeliveryState.of(status, opened, clicked, feedback);

        // THEN
        assertThat(state).isEqualTo(expected);
    }
}
