// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.apikeys.service;

import com.libreoutbox.apikeys.api.dto.ApiKeyResponse;
import com.libreoutbox.apikeys.api.dto.CreateApiKeyRequest;
import com.libreoutbox.apikeys.api.dto.CreatedApiKeyResponse;
import com.libreoutbox.apikeys.entity.ApiKey;
import com.libreoutbox.apikeys.repository.ApiKeyRepository;
import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.common.crypto.SecureTokens;
import com.libreoutbox.common.directory.ApiKeyDirectory;
import com.libreoutbox.common.directory.WorkspaceDirectory;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.common.security.Permission;
import com.libreoutbox.common.security.PrincipalType;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * API keys: {@code lo_} followed by 256 random bits. Callers can only grant scopes they hold
 * themselves, and human-only permissions (member and key management, workspace deletion) are never
 * grantable.
 */
@Service
@RequiredArgsConstructor
public class ApiKeyService implements ApiKeyDirectory {
    public static final String KEY_PREFIX = "lo_";

    /** Limits last-used writes to one per key per minute. */
    private static final Duration LAST_USED_GRANULARITY = Duration.ofMinutes(1);

    private static final int DISPLAY_PREFIX_LENGTH = 10;

    /** Audit target type of API keys. */
    static final String AUDIT_TARGET = "api_key";

    private final ApiKeyRepository keys;
    private final AuditService audit;
    private final WorkspaceDirectory workspaces;
    private final Clock clock;

    @Transactional
    public CreatedApiKeyResponse create(LibreOutboxPrincipal creator, CreateApiKeyRequest request) {
        Set<Permission> scopes = parseScopes(request.scopes(), creator);
        String secret = KEY_PREFIX + SecureTokens.urlSafe();
        ApiKey key =
                keys.saveAndFlush(
                        new ApiKey(
                                creator.workspaceId(),
                                request.name().trim(),
                                secret.substring(0, DISPLAY_PREFIX_LENGTH),
                                Hashes.sha256Hex(secret),
                                join(scopes),
                                creator.userId(),
                                request.expiresAt()));
        audit.record(creator.workspaceId(), "api_key.created", AUDIT_TARGET, key.getId());

        return new CreatedApiKeyResponse(toResponse(key), secret);
    }

    @Transactional(readOnly = true)
    public PageResponse<ApiKeyResponse> list(UUID workspaceId, Pageable pageable) {
        return PageResponse.of(
                keys.findByWorkspaceId(workspaceId, pageable), ApiKeyService::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, ApiKeySummary> findAll(UUID workspaceId, Collection<UUID> keyIds) {
        if (keyIds.isEmpty()) {
            return Map.of();
        }

        return keys.findByWorkspaceIdAndIdIn(workspaceId, keyIds).stream()
                .collect(
                        Collectors.toMap(
                                ApiKey::getId,
                                key ->
                                        new ApiKeySummary(
                                                key.getId(), key.getName(), key.getPrefix())));
    }

    @Transactional
    public void revoke(UUID workspaceId, UUID keyId) {
        ApiKey key =
                keys.findByIdAndWorkspaceId(keyId, workspaceId)
                        .orElseThrow(() -> ApiException.notFound("API key"));

        if (key.getRevokedAt() == null) {
            key.setRevokedAt(clock.instant());
            audit.record(workspaceId, "api_key.revoked", AUDIT_TARGET, keyId);
        }
    }

    /**
     * Resolves a presented secret to a principal, or empty when it is unknown, revoked, expired or
     * belongs to a deleted workspace.
     */
    @Transactional
    public Optional<LibreOutboxPrincipal> authenticate(String secret) {
        if (secret == null || !secret.startsWith(KEY_PREFIX) || secret.length() > 128) {
            return Optional.empty();
        }

        Instant now = clock.instant();

        return keys.findByKeyHash(Hashes.sha256Hex(secret))
                .filter(key -> key.isUsable(now))
                .filter(key -> workspaces.isActive(key.getWorkspaceId()))
                .map(key -> touch(key, now))
                .map(ApiKeyService::toPrincipal);
    }

    private ApiKey touch(ApiKey key, Instant now) {
        if (key.getLastUsedAt() == null
                || key.getLastUsedAt().plus(LAST_USED_GRANULARITY).isBefore(now)) {
            keys.touch(key.getId(), now, now.minus(LAST_USED_GRANULARITY));
        }

        return key;
    }

    private static LibreOutboxPrincipal toPrincipal(ApiKey key) {
        return new LibreOutboxPrincipal(
                PrincipalType.API_KEY,
                key.getCreatedBy(),
                key.getId(),
                key.getWorkspaceId(),
                null,
                split(key.getScopes()));
    }

    private static Set<Permission> parseScopes(
            Set<String> requested, LibreOutboxPrincipal creator) {
        Set<Permission> scopes = EnumSet.noneOf(Permission.class);

        for (String value : requested) {
            Permission permission =
                    Permission.fromValue(value)
                            .orElseThrow(() ->
                                    ApiException.invalidField(
                                            "scopes",
                                            "UNKNOWN",
                                            "contains unknown scope " + value));

            if (permission.humanOnly()) {
                throw ApiException.invalidField(
                        "scopes", "NOT_GRANTABLE", value + " cannot be granted to API keys");
            }

            if (!creator.has(permission)) {
                throw ApiException.invalidField("scopes", "NOT_HELD", "you do not hold " + value);
            }

            scopes.add(permission);
        }

        return scopes;
    }

    private static String join(Set<Permission> scopes) {
        return String.join(" ", scopes.stream().map(Permission::value).sorted().toList());
    }

    private static Set<Permission> split(String scopes) {
        Set<Permission> parsed = EnumSet.noneOf(Permission.class);
        Arrays.stream(scopes.split(" "))
                .map(Permission::fromValue)
                .flatMap(Optional::stream)
                .forEach(parsed::add);

        return parsed;
    }

    private static ApiKeyResponse toResponse(ApiKey key) {
        return new ApiKeyResponse(
                key.getId(),
                key.getName(),
                key.getPrefix(),
                Arrays.stream(key.getScopes().split(" ")).filter(s -> !s.isBlank()).toList(),
                key.getCreatedAt(),
                key.getExpiresAt(),
                key.getLastUsedAt(),
                key.getRevokedAt());
    }
}
