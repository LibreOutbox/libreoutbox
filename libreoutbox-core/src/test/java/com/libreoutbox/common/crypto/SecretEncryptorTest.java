// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SecretEncryptorTest {
    private static final String KEY = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";
    private static final String OTHER_KEY = "ZmVkY2JhOTg3NjU0MzIxMGZlZGNiYTk4NzY1NDMyMTA=";

    private final SecretEncryptor encryptor =
            new SecretEncryptor(new LocalKeyEncryptionProvider("k1:" + KEY));

    @Test
    void given_secret_when_encryptAndDecrypt_then_roundTripsWithoutStoringPlaintext() {
        // GIVEN
        String plaintext = "smtp-pässwörd-🔒";

        // WHEN
        EncryptedSecret encrypted = encryptor.encrypt(plaintext, "ws|provider|1");
        String decrypted = encryptor.decrypt(encrypted, "ws|provider|1");

        // THEN
        assertThat(decrypted).isEqualTo(plaintext);
        assertThat(encrypted.keyId()).isEqualTo("k1");
        assertThat(encrypted.algorithm()).isEqualTo("A256GCM");
        assertThat(new String(encrypted.ciphertext(), StandardCharsets.ISO_8859_1))
                .doesNotContain("pässwörd");
    }

    @Test
    void given_sameSecretTwice_when_encrypt_then_ciphertextsDiffer() {
        // WHEN
        EncryptedSecret first = encryptor.encrypt("same", "ctx");
        EncryptedSecret second = encryptor.encrypt("same", "ctx");

        // THEN
        assertThat(first.ciphertext()).isNotEqualTo(second.ciphertext());
        assertThat(first.wrappedKey()).isNotEqualTo(second.wrappedKey());
    }

    @Test
    void given_otherContext_when_decrypt_then_fails() {
        // GIVEN
        EncryptedSecret encrypted = encryptor.encrypt("secret", "workspace-a|provider|1");

        // WHEN
        // THEN
        assertThatThrownBy(() -> encryptor.decrypt(encrypted, "workspace-b|provider|1"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void given_tamperedCiphertext_when_decrypt_then_fails() {
        // GIVEN
        EncryptedSecret encrypted = encryptor.encrypt("secret", "ctx");
        encrypted.ciphertext()[encrypted.ciphertext().length - 1] ^= 1;

        // WHEN
        // THEN
        assertThatThrownBy(() -> encryptor.decrypt(encrypted, "ctx"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void given_rotatedKeyring_when_decryptingOldSecret_then_oldKeyStillDecryptsAndNewKeyEncrypts() {
        // GIVEN
        EncryptedSecret old = encryptor.encrypt("secret", "ctx");
        SecretEncryptor rotated =
                new SecretEncryptor(
                        new LocalKeyEncryptionProvider("k2:" + OTHER_KEY + ",k1:" + KEY));

        // WHEN
        String decrypted = rotated.decrypt(old, "ctx");
        EncryptedSecret fresh = rotated.encrypt("secret", "ctx");

        // THEN
        assertThat(decrypted).isEqualTo("secret");
        assertThat(fresh.keyId()).isEqualTo("k2");
    }

    @Test
    void given_unknownKeyId_when_decrypt_then_fails() {
        // GIVEN
        EncryptedSecret encrypted = encryptor.encrypt("secret", "ctx");
        SecretEncryptor other =
                new SecretEncryptor(new LocalKeyEncryptionProvider("k9:" + OTHER_KEY));

        // WHEN
        // THEN
        assertThatThrownBy(() -> other.decrypt(encrypted, "ctx"))
                .hasMessageContaining("Unknown key-encryption key");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "   ",
                "nokeyid",
                "bad id:MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
                "k1:not-base64!!",
                "k1:c2hvcnQ=",
                // 16 bytes (AES-128): too weak against a quantum attacker
                "k1:MDEyMzQ1Njc4OWFiY2RlZg==",
                // 64 bytes: not an AES-256 key
                "k1:MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWYwMTIzNDU2Nzg5YWJjZGVmMDEyMzQ1Njc4OWFiY2RlZg==",
                "k1:MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=,k1:ZmVkY2JhOTg3NjU0MzIxMGZlZGNiYTk4NzY1NDMyMTA="
            })
    void given_invalidKeyring_when_creatingProvider_then_startupFails(String keyring) {
        // WHEN
        // THEN
        assertThatThrownBy(() -> new LocalKeyEncryptionProvider(keyring))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void given_malformedPayload_when_decrypt_then_fails() {
        // GIVEN
        EncryptedSecret encrypted = encryptor.encrypt("secret", "ctx");
        EncryptedSecret truncated =
                new EncryptedSecret(
                        encrypted.algorithm(),
                        encrypted.keyId(),
                        encrypted.wrappedKey(),
                        new byte[4]);

        // WHEN
        // THEN
        assertThatThrownBy(() -> encryptor.decrypt(truncated, "ctx"))
                .hasMessageContaining("malformed");
    }

    @ParameterizedTest
    @ValueSource(strings = {"A128GCM", "", "a256gcm"})
    void given_unsupportedAlgorithm_when_decrypt_then_fails(String algorithm) {
        // GIVEN
        EncryptedSecret encrypted = encryptor.encrypt("secret", "ctx");
        EncryptedSecret relabelled =
                new EncryptedSecret(
                        algorithm,
                        encrypted.keyId(),
                        encrypted.wrappedKey(),
                        encrypted.ciphertext());

        // WHEN
        // THEN
        assertThatThrownBy(() -> encryptor.decrypt(relabelled, "ctx"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported encryption algorithm");
    }
}
