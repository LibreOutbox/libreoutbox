// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.libreoutbox.common.crypto.EncryptedSecret;
import com.libreoutbox.common.crypto.LocalKeyEncryptionProvider;
import com.libreoutbox.common.crypto.SecretEncryptor;
import java.lang.reflect.Field;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class EncryptedSecretColumnsTest {
    private static final String KEY = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";

    private final SecretEncryptor encryptor =
            new SecretEncryptor(new LocalKeyEncryptionProvider("k1:" + KEY));

    @Test
    void given_encryptedSecret_when_storedAndRead_then_algorithmIsLabelledAndSecretDecrypts()
            throws Exception {
        // GIVEN
        EncryptedSecret encrypted = encryptor.encrypt("secret", "ctx");

        // WHEN
        EncryptedSecretColumns columns = EncryptedSecretColumns.of(encrypted);
        EncryptedSecret read = columns.toEncryptedSecret();

        // THEN
        assertThat(column(columns, "ciphertext")).startsWith("A256GCM:");
        assertThat(column(columns, "keyId")).isEqualTo("k1");
        assertThat(read.algorithm()).isEqualTo(SecretEncryptor.AES_256_GCM);
        assertThat(encryptor.decrypt(read, "ctx")).isEqualTo("secret");
    }

    @Test
    void given_ciphertextWithoutAlgorithmLabel_when_read_then_rejected() throws Exception {
        // GIVEN
        EncryptedSecret encrypted = encryptor.encrypt("secret", "ctx");
        EncryptedSecretColumns columns = EncryptedSecretColumns.of(encrypted);
        setColumn(
                columns, "ciphertext", Base64.getEncoder().encodeToString(encrypted.ciphertext()));

        // WHEN
        Throwable thrown = catchThrowable(columns::toEncryptedSecret);

        // THEN
        assertThat(thrown).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void given_unknownAlgorithmLabel_when_read_then_labelIsKeptForTheEncryptorToReject()
            throws Exception {
        // GIVEN
        EncryptedSecretColumns columns =
                EncryptedSecretColumns.of(encryptor.encrypt("secret", "ctx"));
        String stored = column(columns, "ciphertext");
        setColumn(columns, "ciphertext", "X99:" + stored.substring(stored.indexOf(':') + 1));

        // WHEN
        EncryptedSecret read = columns.toEncryptedSecret();

        // THEN
        assertThat(read.algorithm()).isEqualTo("X99");
    }

    private static String column(EncryptedSecretColumns columns, String name) throws Exception {
        Field field = EncryptedSecretColumns.class.getDeclaredField(name);
        field.setAccessible(true);

        return (String) field.get(columns);
    }

    private static void setColumn(EncryptedSecretColumns columns, String name, String value)
            throws Exception {
        Field field = EncryptedSecretColumns.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(columns, value);
    }
}
