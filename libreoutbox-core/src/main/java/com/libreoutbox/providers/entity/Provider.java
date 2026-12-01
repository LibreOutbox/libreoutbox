// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.entity;

import com.libreoutbox.common.entity.EncryptedSecretColumns;
import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import com.libreoutbox.common.json.Json;
import com.libreoutbox.common.json.JsonMapConverter;
import com.libreoutbox.providers.model.ProviderStatus;
import com.libreoutbox.providers.model.TrackingSource;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A provider. Non-secret settings (such as an SMTP host) are JSON; secret settings (passwords, API
 * keys, webhook tokens) are one envelope-encrypted JSON object in the secret columns. The feedback
 * token, which authenticates the provider's webhook calls, is stored as a SHA-256 hash only.
 */
@Getter
@Setter
@Entity
@Table(name = "providers")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Provider extends WorkspaceScopedEntity {
    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, updatable = false, length = 20)
    private String type;

    @Column(name = "from_email", nullable = false, length = 320)
    private String fromEmail;

    @Column(name = "from_name", length = 100)
    private String fromName;

    @Column(name = "reply_to", length = 320)
    private String replyTo;

    @Convert(converter = JsonMapConverter.class)
    @Column(nullable = false, length = 4000)
    private Map<String, Object> settings = new LinkedHashMap<>();

    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    @Embedded
    private EncryptedSecretColumns secret;

    /** {@code TRUE} for the default provider, {@code null} otherwise (see the unique key). */
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    @Column(name = "is_default")
    private Boolean defaultMarker;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProviderStatus status = ProviderStatus.ACTIVE;

    @Column(name = "last_tested_at")
    private Instant lastTestedAt;

    @Column(name = "last_test_succeeded")
    private Boolean lastTestSucceeded;

    @Column(name = "max_sends_per_second")
    private Integer maxSendsPerSecond;

    @Column(name = "feedback_token_hash", length = 64)
    private String feedbackTokenHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "tracking_source", nullable = false, length = 20)
    private TrackingSource trackingSource = TrackingSource.LIBREOUTBOX;

    public Provider(UUID workspaceId, String name, String type) {
        super(workspaceId);
        this.name = name;
        this.type = type;
    }

    public boolean isDefault() {
        return Boolean.TRUE.equals(defaultMarker);
    }

    public void setDefault(boolean isDefault) {
        this.defaultMarker = isDefault ? Boolean.TRUE : null;
    }

    /**
     * Stores the settings in their JSON form (for example integers as {@code Integer}, not the
     * validator's {@code Long}). Hibernate dirty-checks the map against a JSON round trip of
     * itself, so any other form would issue a redundant UPDATE on every flush.
     */
    public void setSettings(Map<String, Object> settings) {
        this.settings = Json.readMap(Json.write(settings));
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

    public void recordTest(Instant at, boolean succeeded) {
        this.lastTestedAt = at;
        this.lastTestSucceeded = succeeded;
    }
}
