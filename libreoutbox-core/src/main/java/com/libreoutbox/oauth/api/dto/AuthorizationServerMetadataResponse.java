// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** OAuth 2.0 authorization server metadata (RFC 8414). */
@Schema(description = "Authorization server metadata (RFC 8414)")
public record AuthorizationServerMetadataResponse(
        String issuer,
        @JsonProperty("authorization_endpoint") String authorizationEndpoint,
        @JsonProperty("token_endpoint") String tokenEndpoint,
        @JsonProperty("revocation_endpoint") String revocationEndpoint,
        @JsonProperty("scopes_supported") List<String> scopesSupported,
        @JsonProperty("response_types_supported") List<String> responseTypesSupported,
        @JsonProperty("response_modes_supported") List<String> responseModesSupported,
        @JsonProperty("grant_types_supported") List<String> grantTypesSupported,
        @JsonProperty("token_endpoint_auth_methods_supported")
                List<String> tokenEndpointAuthMethodsSupported,
        @JsonProperty("revocation_endpoint_auth_methods_supported")
                List<String> revocationEndpointAuthMethodsSupported,
        @JsonProperty("code_challenge_methods_supported")
                List<String> codeChallengeMethodsSupported,
        @JsonProperty("authorization_response_iss_parameter_supported")
                boolean authorizationResponseIssParameterSupported,
        @JsonProperty("client_id_metadata_document_supported")
                boolean clientIdMetadataDocumentSupported) {}
