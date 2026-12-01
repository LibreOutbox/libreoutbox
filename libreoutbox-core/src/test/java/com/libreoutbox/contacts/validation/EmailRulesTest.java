// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.validation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class EmailRulesTest {

    @ParameterizedTest
    @ValueSource(
            strings = {
                "ada@example.com",
                "ada.lovelace+news@mail.example.co.uk",
                "o'brien@example.ie",
                "user_1-2@sub-domain.example",
                "δοκιμή@παράδειγμα.δοκιμή"
            })
    void given_wellFormedAddress_when_isValid_then_true(String email) {
        // WHEN
        boolean valid = EmailRules.isValid(email);

        // THEN
        assertThat(valid).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(
            strings = {
                "",
                "plain",
                "@example.com",
                "ada@",
                "ada@localhost",
                "ada@@example.com",
                "a@b@example.com",
                "ada lovelace@example.com",
                "ada@exa mple.com",
                ".ada@example.com",
                "ada.@example.com",
                "a..da@example.com",
                "ada@example..com",
                "ada@-example.com",
                "ada@example-.com",
                "ada@example.com\r\nBcc: x@example.com",
                "<ada@example.com>",
                "ada,bob@example.com",
                "ada@example.com;"
            })
    void given_malformedAddress_when_isValid_then_false(String email) {
        // WHEN
        boolean valid = EmailRules.isValid(email);

        // THEN
        assertThat(valid).isFalse();
    }

    @ParameterizedTest
    @ValueSource(ints = {65, 400})
    void given_tooLongParts_when_isValid_then_false(int length) {
        // GIVEN
        String email =
                length == 65
                        ? "a".repeat(65) + "@example.com"
                        : "a@" + "b".repeat(60) + "." + "c".repeat(length);

        // WHEN
        boolean valid = EmailRules.isValid(email);

        // THEN
        assertThat(valid).isFalse();
    }
}
