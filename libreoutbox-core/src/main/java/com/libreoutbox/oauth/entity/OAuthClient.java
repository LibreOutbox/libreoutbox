// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.entity;

import com.libreoutbox.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A public OAuth client (an MCP client such as Claude or ChatGPT), identified by the HTTPS URL of
 * its client ID metadata document and stored as a cache of that document. Clients authenticate with
 * PKCE only, so no client secret exists. Clients are installation-wide; what a client may do is
 * decided per user and workspace by grants.
 */
@Getter
@Setter
@Entity
@Table(name = "oauth_clients")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OAuthClient extends BaseEntity {
    private static final String SEPARATOR = "\n";

    @Column(name = "client_id", nullable = false, updatable = false, length = 1000)
    private String clientId;

    @Column(name = "client_name", nullable = false, length = 200)
    private String clientName;

    @Column(name = "client_uri", length = 1000)
    private String clientUri;

    @Column(name = "logo_uri", length = 1000)
    private String logoUri;

    /** Registered redirect URIs, one per line. */
    @Column(name = "redirect_uris", nullable = false, length = 10000)
    private String redirectUris;

    @Column(name = "software_id", length = 200)
    private String softwareId;

    @Column(name = "software_version", length = 100)
    private String softwareVersion;

    @Column(name = "metadata_fetched_at")
    private Instant metadataFetchedAt;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    public OAuthClient(String clientId) {
        this.clientId = clientId;
    }

    public List<String> redirectUriList() {
        return Arrays.stream(redirectUris.split(SEPARATOR, -1))
                .filter(uri -> !uri.isBlank())
                .toList();
    }

    public void setRedirectUriList(List<String> uris) {
        this.redirectUris = String.join(SEPARATOR, uris);
    }
}
