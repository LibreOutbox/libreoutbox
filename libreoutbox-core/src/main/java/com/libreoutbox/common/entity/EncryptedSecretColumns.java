// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.entity;

import com.libreoutbox.common.crypto.EncryptedSecret;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.util.Base64;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * The columns of an envelope-encrypted secret ({@code secret_key_id}, {@code secret_wrapped_key},
 * {@code secret_ciphertext}). Bytes are stored as base64 text, which maps to the same JDBC type on
 * H2 and PostgreSQL. The ciphertext column starts with the algorithm identifier ({@code
 * A256GCM:<base64>}); a value without one is rejected. Never exposes the plaintext; decrypt with
 * {@code SecretEncryptor}.
 */
@Embeddable
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EncryptedSecretColumns {
    private static final char ALGORITHM_SEPARATOR = ':';

    @Column(name = "secret_key_id", length = 255)
    private String keyId;

    @Column(name = "secret_wrapped_key", length = 1024)
    private String wrappedKey;

    @Column(name = "secret_ciphertext", length = 4096)
    private String ciphertext;

    private EncryptedSecretColumns(EncryptedSecret secret) {
        this.keyId = secret.keyId();
        this.wrappedKey = Base64.getEncoder().encodeToString(secret.wrappedKey());
        this.ciphertext =
                secret.algorithm()
                        + ALGORITHM_SEPARATOR
                        + Base64.getEncoder().encodeToString(secret.ciphertext());
    }

    public static EncryptedSecretColumns of(EncryptedSecret secret) {
        return new EncryptedSecretColumns(secret);
    }

    public EncryptedSecret toEncryptedSecret() {
        int separator = ciphertext.indexOf(ALGORITHM_SEPARATOR);

        if (separator <= 0) {
            throw new IllegalStateException("Stored secret has no algorithm identifier");
        }

        return new EncryptedSecret(
                ciphertext.substring(0, separator),
                keyId,
                Base64.getDecoder().decode(wrappedKey),
                Base64.getDecoder().decode(ciphertext.substring(separator + 1)));
    }

    /** Whether all columns are present (Hibernate may also return an empty instance). */
    public boolean isPresent() {
        return keyId != null && wrappedKey != null && ciphertext != null;
    }

    @Override
    public String toString() {
        return "EncryptedSecretColumns[keyId=" + keyId + "]";
    }
}
