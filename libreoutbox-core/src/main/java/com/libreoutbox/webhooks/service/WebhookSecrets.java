// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.webhooks.service;

import com.libreoutbox.common.crypto.SecretEncryptor;
import com.libreoutbox.common.entity.EncryptedSecretColumns;
import com.libreoutbox.webhooks.entity.WebhookEndpoint;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Encrypts and decrypts signing secrets, bound to the workspace and endpoint. */
@Component
@RequiredArgsConstructor
public class WebhookSecrets {
    private final SecretEncryptor encryptor;

    /** Stores the secret, or removes it when empty. */
    public void store(WebhookEndpoint endpoint, String secret) {
        if (secret == null || secret.isEmpty()) {
            endpoint.setSecret(null);

            return;
        }

        endpoint.setSecret(EncryptedSecretColumns.of(encryptor.encrypt(secret, context(endpoint))));
    }

    /** The decrypted secret, or {@code null}. */
    public String secret(WebhookEndpoint endpoint) {
        return endpoint.secret()
                .map(stored -> encryptor.decrypt(stored.toEncryptedSecret(), context(endpoint)))
                .orElse(null);
    }

    static String context(WebhookEndpoint endpoint) {
        return endpoint.getWorkspaceId() + "|webhook|" + endpoint.getId() + "|signing-secret";
    }
}
