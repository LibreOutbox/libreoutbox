// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.crypto;

import com.libreoutbox.spi.crypto.KeyEncryptionProvider;
import com.libreoutbox.spi.crypto.KeyEncryptionProvider.WrappedKey;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.crypto.spec.SecretKeySpec;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Envelope encryption of secrets: a random AES-256 data key per secret encrypts the value, and the
 * KEK provider wraps the data key. The context (for example {@code
 * workspaceId|providerId|password}) is used as associated data for both layers, so a ciphertext
 * copied to another row fails to decrypt.
 *
 * <p>Every ciphertext records the algorithm that produced it ({@link #AES_256_GCM}) and the id of
 * its key-encryption key, so a future algorithm can be introduced next to the current one and
 * stored secrets re-encrypted gradually. Only symmetric primitives with 256-bit keys are used,
 * which stay secure against quantum computers (Grover's algorithm at most halves their strength).
 */
@Component
@RequiredArgsConstructor
public class SecretEncryptor {
    /** AES-256-GCM with a random 96-bit nonce and a 128-bit tag (the JOSE name of the cipher). */
    public static final String AES_256_GCM = "A256GCM";

    private static final int DATA_KEY_BYTES = 32;

    private final KeyEncryptionProvider keyEncryption;

    public EncryptedSecret encrypt(String plaintext, String context) {
        byte[] aad = context.getBytes(StandardCharsets.UTF_8);
        byte[] dataKey = SecureTokens.randomBytes(DATA_KEY_BYTES);

        try {
            byte[] ciphertext =
                    AesGcm.encrypt(
                            new SecretKeySpec(dataKey, "AES"),
                            plaintext.getBytes(StandardCharsets.UTF_8),
                            aad);
            WrappedKey wrapped = keyEncryption.wrap(dataKey, aad);

            return new EncryptedSecret(
                    AES_256_GCM, wrapped.keyId(), wrapped.ciphertext(), ciphertext);
        } finally {
            Arrays.fill(dataKey, (byte) 0);
        }
    }

    public String decrypt(EncryptedSecret secret, String context) {
        if (!AES_256_GCM.equals(secret.algorithm())) {
            throw new IllegalArgumentException(
                    "Unsupported encryption algorithm " + secret.algorithm());
        }

        byte[] aad = context.getBytes(StandardCharsets.UTF_8);
        byte[] dataKey =
                keyEncryption.unwrap(new WrappedKey(secret.keyId(), secret.wrappedKey()), aad);

        try {
            byte[] plaintext =
                    AesGcm.decrypt(new SecretKeySpec(dataKey, "AES"), secret.ciphertext(), aad);

            return new String(plaintext, StandardCharsets.UTF_8);
        } finally {
            Arrays.fill(dataKey, (byte) 0);
        }
    }
}
