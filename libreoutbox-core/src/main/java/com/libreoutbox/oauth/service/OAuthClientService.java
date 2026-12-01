// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.service;

import com.libreoutbox.oauth.config.OAuthProperties;
import com.libreoutbox.oauth.entity.OAuthClient;
import com.libreoutbox.oauth.model.ClientMetadata;
import com.libreoutbox.oauth.model.OAuthError;
import com.libreoutbox.oauth.model.OAuthException;
import com.libreoutbox.oauth.policy.ClientMetadataFetchLimits;
import com.libreoutbox.oauth.repository.OAuthClientRepository;
import com.libreoutbox.oauth.validation.ClientMetadataValidator;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * OAuth clients, which are identified only by client ID metadata documents (an HTTPS URL as the
 * client id); dynamic client registration is not supported. A document is only fetched for a
 * signed-in user opening the consent screen (never for anonymous requests), within the {@link
 * ClientMetadataFetchLimits}, and the stored client is reused until {@code refreshAfter} has
 * passed.
 */
@Service
@RequiredArgsConstructor
public class OAuthClientService {
    private static final Duration LAST_USED_GRANULARITY = Duration.ofMinutes(5);
    private static final int CLEANUP_BATCH = 500;

    private final OAuthClientRepository clients;
    private final ClientMetadataDocumentFetcher fetcher;
    private final ClientMetadataFetchLimits fetchLimits;
    private final OAuthProperties properties;
    private final Clock clock;

    /** A stored client, without fetching anything. */
    @Transactional(readOnly = true)
    public Optional<OAuthClient> find(String clientId) {
        if (clientId == null || clientId.isBlank() || clientId.length() > 1000) {
            return Optional.empty();
        }

        return clients.findByClientId(clientId);
    }

    @Transactional(readOnly = true)
    public Optional<OAuthClient> findById(UUID id) {
        return clients.findById(id);
    }

    /** Whether the client id is a metadata document URL that can be resolved on consent. */
    public boolean isMetadataDocumentClient(String clientId) {
        return ClientMetadataDocumentFetcher.isDocumentUrl(clientId);
    }

    /**
     * The client for a consent screen opened by {@code userId}: the stored client, refreshed from
     * its metadata document when that is due. Runs outside any transaction (a caller's transaction
     * is suspended), so the document fetch never holds one; the lookup and the save each use their
     * own short transaction.
     *
     * @throws OAuthException {@code invalid_client} when the client id is not a metadata document
     *     URL or its document cannot be fetched or is invalid; {@code temporarily_unavailable} when
     *     a fetch limit is reached and nothing is stored
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public OAuthClient resolveForConsent(String clientId, UUID userId) {
        if (!isMetadataDocumentClient(clientId)) {
            throw new OAuthException(
                    OAuthError.INVALID_CLIENT,
                    "The client_id must be the HTTPS URL of a client ID metadata document.");
        }

        Optional<OAuthClient> stored = clients.findByClientId(clientId);

        if (stored.isPresent() && !refreshDue(stored.get())) {
            return stored.get();
        }

        if (!fetchLimits.tryAcquire(clientId, userId)) {
            return stored.orElseThrow(() ->
                    new OAuthException(
                            OAuthError.TEMPORARILY_UNAVAILABLE,
                            "Too many client metadata lookups; try again later."));
        }

        Optional<Map<String, Object>> document = fetcher.fetch(clientId);

        if (document.isEmpty()) {
            return stored.orElseThrow(() ->
                    new OAuthException(
                            OAuthError.INVALID_CLIENT,
                            "The client metadata document could not be retrieved."));
        }

        ClientMetadata metadata = ClientMetadataValidator.document(document.get(), clientId);
        OAuthClient client = stored.orElseGet(() -> new OAuthClient(clientId));
        apply(client, metadata);
        client.setMetadataFetchedAt(clock.instant());

        return clients.save(client);
    }

    /** Records that the client obtained or refreshed tokens (at most every few minutes). */
    @Transactional
    public void touch(UUID id) {
        Instant now = clock.instant();
        clients.touch(id, now, now.minus(LAST_USED_GRANULARITY));
    }

    /**
     * Deletes one batch of stored clients that never obtained a grant (consent screens that were
     * opened but never approved); their documents are fetched again when needed.
     */
    @Transactional
    public int deleteUnused() {
        Instant cutoff = clock.instant().minus(properties.unusedClientRetention());
        var ids = clients.findUnusedIds(cutoff, PageRequest.of(0, CLEANUP_BATCH));

        return ids.isEmpty() ? 0 : clients.deleteByIds(ids);
    }

    private boolean refreshDue(OAuthClient client) {
        Instant fetchedAt = client.getMetadataFetchedAt();

        return fetchedAt == null
                || fetchedAt
                        .plus(properties.clientMetadataDocuments().refreshAfter())
                        .isBefore(clock.instant());
    }

    private static void apply(OAuthClient client, ClientMetadata metadata) {
        client.setClientName(metadata.clientName());
        client.setClientUri(metadata.clientUri());
        client.setLogoUri(metadata.logoUri());
        client.setRedirectUriList(metadata.redirectUris());
        client.setSoftwareId(metadata.softwareId());
        client.setSoftwareVersion(metadata.softwareVersion());
    }
}
