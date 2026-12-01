// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.service;

import com.libreoutbox.common.crypto.SecretEncryptor;
import com.libreoutbox.common.entity.EncryptedSecretColumns;
import com.libreoutbox.common.json.Json;
import com.libreoutbox.providers.entity.Provider;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Encrypts and decrypts the secret settings of a provider as one JSON object. The encryption
 * context binds the ciphertext to the workspace and provider, so a value copied to another row
 * cannot be decrypted.
 */
@Component
@RequiredArgsConstructor
public class ProviderSecrets {
    private final SecretEncryptor encryptor;

    /** Stores the secrets on the provider, or clears them when there are none. */
    public void store(Provider provider, Map<String, String> secrets) {
        if (secrets.isEmpty()) {
            provider.setSecret(null);

            return;
        }

        provider.setSecret(
                EncryptedSecretColumns.of(
                        encryptor.encrypt(Json.write(secrets), context(provider))));
    }

    /** The decrypted secrets (empty when none are stored). */
    public Map<String, String> secrets(Provider provider) {
        return provider.secret()
                .map(secret ->
                        decode(encryptor.decrypt(secret.toEncryptedSecret(), context(provider))))
                .orElse(Map.of());
    }

    private static Map<String, String> decode(String json) {
        Map<String, String> secrets = new LinkedHashMap<>();
        Json.readMap(json).forEach((name, value) -> secrets.put(name, String.valueOf(value)));

        return secrets;
    }

    static String context(Provider provider) {
        return provider.getWorkspaceId() + "|provider|" + provider.getId() + "|secrets";
    }
}
