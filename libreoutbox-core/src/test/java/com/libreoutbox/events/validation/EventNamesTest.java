// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.events.validation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class EventNamesTest {

    @ParameterizedTest
    @CsvSource({
        "order.completed, true, false",
        "user:signed_up-v2, true, false",
        "email.opened, true, true",
        "Contact.Created, true, true",
        "system.tick, true, true",
        "emails.digest, true, false",
        "has space, false, false",
        "'', false, false",
        "ünïcode, false, false"
    })
    void given_name_when_checked_then_validityAndReservation(
            String name, boolean valid, boolean reserved) {
        // WHEN
        boolean isValid = EventNames.isValid(name);
        boolean isReserved = EventNames.isReserved(name);

        // THEN
        assertThat(isValid).isEqualTo(valid);
        assertThat(isReserved).isEqualTo(reserved);
    }
}
