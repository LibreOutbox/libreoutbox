// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.webhooks.entity;

import com.libreoutbox.common.entity.EncryptedSecretColumns;
import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.Optional;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A named webhook target of sequence WEBHOOK steps; the signing secret is encrypted. */
@Getter
@Setter
@Entity
@Table(name = "webhook_endpoints")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WebhookEndpoint extends WorkspaceScopedEntity {
    @Column(name = "endpoint_key", nullable = false, length = 100)
    private String key;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 2048)
    private String url;

    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    @Embedded
    private EncryptedSecretColumns secret;

    public WebhookEndpoint(UUID workspaceId, String key, String name, String url) {
        super(workspaceId);
        this.key = key;
        this.name = name;
        this.url = url;
    }

    public Optional<EncryptedSecretColumns> secret() {
        return Optional.ofNullable(secret).filter(EncryptedSecretColumns::isPresent);
    }

    public void setSecret(EncryptedSecretColumns secret) {
        this.secret = secret;
    }

    public boolean hasSecret() {
        return secret().isPresent();
    }
}
