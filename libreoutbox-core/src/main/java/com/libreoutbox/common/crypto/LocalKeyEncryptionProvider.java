// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.crypto;

import com.libreoutbox.spi.crypto.KeyEncryptionProvider;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/**
 * Key-encryption keys from configuration: {@code id:base64Key,id2:base64Key}. The first key wraps
 * new data keys; all keys can unwrap, which allows rotation without re-encrypting every secret at
 * once. Every key must be exactly 32 random bytes (AES-256): shorter keys are rejected at start-up,
 * because a 128-bit key keeps only about 64 bits of security against a quantum attacker (Grover).
 * Data keys are wrapped with AES-256-GCM.
 */
public class LocalKeyEncryptionProvider implements KeyEncryptionProvider {
    private static final int KEY_BYTES = 32;

    private final String primaryKeyId;
    private final Map<String, SecretKey> keys;

    public LocalKeyEncryptionProvider(String keyring) {
        this.keys = parse(keyring);
        this.primaryKeyId = keys.keySet().iterator().next();
    }

    @Override
    public WrappedKey wrap(byte[] dataKey, byte[] context) {
        return new WrappedKey(
                primaryKeyId, AesGcm.encrypt(keys.get(primaryKeyId), dataKey, context));
    }

    @Override
    public byte[] unwrap(WrappedKey wrappedKey, byte[] context) {
        SecretKey key = keys.get(wrappedKey.keyId());

        if (key == null) {
            throw new IllegalArgumentException("Unknown key-encryption key " + wrappedKey.keyId());
        }

        return AesGcm.decrypt(key, wrappedKey.ciphertext(), context);
    }

    private static Map<String, SecretKey> parse(String keyring) {
        if (keyring == null || keyring.isBlank()) {
            throw new IllegalStateException(
                    "libreoutbox.encryption.keys is required (generate one with: echo \"k1:$(openssl rand -base64 32)\")");
        }

        Map<String, SecretKey> parsed = new LinkedHashMap<>();

        for (String entry : keyring.split(",", -1)) {
            String[] parts = entry.trim().split(":", 2);

            if (parts.length != 2 || !parts[0].matches("[A-Za-z0-9_-]{1,32}")) {
                throw new IllegalStateException(
                        "Encryption keys must be formatted as id:base64Key");
            }

            if (parsed.put(parts[0], decodeKey(parts[0], parts[1])) != null) {
                throw new IllegalStateException(
                        "Encryption key id " + parts[0] + " is used more than once");
            }
        }

        return parsed;
    }

    private static SecretKey decodeKey(String id, String encoded) {
        byte[] bytes;

        try {
            bytes = Base64.getDecoder().decode(encoded.trim());
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "Encryption key " + id + " is not valid base64", exception);
        }

        if (bytes.length != KEY_BYTES) {
            throw new IllegalStateException("Encryption key " + id + " must be 32 bytes (AES-256)");
        }

        return new SecretKeySpec(bytes, "AES");
    }
}
