// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.contacts.model.ContactReference;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class ContactReferencesTest {

    @Test
    void given_emailAndExternalId_when_validate_then_emailNormalized() {
        // WHEN
        ContactReference reference =
                ContactReferences.validate(
                        new ContactReference(null, " Ada@Example.com ", "crm:42"));

        // THEN
        assertThat(reference.email()).isEqualTo("ada@example.com");
        assertThat(reference.externalId()).isEqualTo("crm:42");
        assertThat(reference.toString()).doesNotContain("ada");
    }

    @Test
    void given_id_when_validate_then_unchanged() {
        // GIVEN
        UUID id = UUID.randomUUID();

        // WHEN
        ContactReference reference = ContactReferences.validate(ContactReference.byId(id));

        // THEN
        assertThat(reference).isEqualTo(ContactReference.byId(id));
    }

    static Stream<Arguments> invalidReferences() {
        return Stream.of(
                Arguments.of(null, "contact", "REQUIRED"),
                Arguments.of(new ContactReference(null, null, null), "contact", "REQUIRED"),
                Arguments.of(
                        new ContactReference(UUID.randomUUID(), "a@example.com", null),
                        "contact",
                        "INVALID"),
                Arguments.of(
                        new ContactReference(UUID.randomUUID(), null, "x"), "contact", "INVALID"),
                Arguments.of(ContactReference.byEmail("nope"), "contact.email", "INVALID"),
                Arguments.of(
                        ContactReference.byExternalId("has space"),
                        "contact.externalId",
                        "INVALID"));
    }

    @ParameterizedTest
    @MethodSource("invalidReferences")
    void given_invalidReference_when_validate_then_fieldError(
            ContactReference reference, String field, String code) {
        // WHEN
        Throwable thrown = catchThrowable(() -> ContactReferences.validate(reference));

        // THEN
        assertThat(thrown)
                .isInstanceOfSatisfying(
                        ApiException.class,
                        exception -> {
                            assertThat(exception.fieldErrors().getFirst().field()).isEqualTo(field);
                            assertThat(exception.fieldErrors().getFirst().code()).isEqualTo(code);
                        });
    }
}
