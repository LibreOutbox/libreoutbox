// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.libreoutbox.oauth.model.ClientMetadata;
import com.libreoutbox.oauth.model.OAuthError;
import com.libreoutbox.oauth.model.OAuthException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class ClientMetadataValidatorTest {
    private static final String URL = "https://chatgpt.com/oauth/client.json";

    @Test
    void given_minimalDocument_when_validated_then_nameLogoAndRedirectUrisAreKept() {
        // GIVEN
        Map<String, Object> document =
                document(
                        "redirect_uris",
                        List.of("https://client.example.com/cb"),
                        "logo_uri",
                        "https://client.example.com/logo.png");

        // WHEN
        ClientMetadata metadata = ClientMetadataValidator.document(document, URL);

        // THEN
        assertThat(metadata.clientName()).isEqualTo("Client");
        assertThat(metadata.logoUri()).isEqualTo("https://client.example.com/logo.png");
        assertThat(metadata.redirectUris()).containsExactly("https://client.example.com/cb");
    }

    @ParameterizedTest
    @MethodSource("grantTypesOfRealClients")
    void given_documentListingExtraGrantTypes_when_validated_then_accepted(
            List<String> grantTypes) {
        // GIVEN
        Map<String, Object> document =
                document(
                        "redirect_uris",
                        List.of("https://client.example.com/cb"),
                        "grant_types",
                        grantTypes,
                        "response_types",
                        List.of("code"));

        // WHEN
        ClientMetadata metadata = ClientMetadataValidator.document(document, URL);

        // THEN
        assertThat(metadata.clientName()).isEqualTo("Client");
    }

    static Stream<Arguments> grantTypesOfRealClients() {
        return Stream.of(
                Arguments.of(
                        List.of(
                                "authorization_code",
                                "refresh_token",
                                "urn:ietf:params:oauth:grant-type:device_code")),
                Arguments.of(
                        List.of(
                                "authorization_code",
                                "refresh_token",
                                "urn:ietf:params:oauth:grant-type:jwt-bearer")));
    }

    static Stream<Arguments> invalidDocuments() {
        return Stream.of(
                Arguments.of(document(), OAuthError.INVALID_REDIRECT_URI),
                Arguments.of(
                        document("redirect_uris", List.of("http://evil.example.com/cb")),
                        OAuthError.INVALID_REDIRECT_URI),
                Arguments.of(
                        document(
                                "redirect_uris",
                                List.of("https://c.example.com/cb"),
                                "token_endpoint_auth_method",
                                "client_secret_basic"),
                        OAuthError.INVALID_CLIENT_METADATA),
                Arguments.of(
                        document(
                                "redirect_uris", List.of("https://c.example.com/cb"),
                                "grant_types", List.of("client_credentials")),
                        OAuthError.INVALID_CLIENT_METADATA),
                Arguments.of(
                        document(
                                "redirect_uris", List.of("https://c.example.com/cb"),
                                "response_types", List.of("token")),
                        OAuthError.INVALID_CLIENT_METADATA),
                Arguments.of(
                        document(
                                "redirect_uris",
                                List.of("https://c.example.com/cb"),
                                "logo_uri",
                                "http://c.example.com/logo.png"),
                        OAuthError.INVALID_CLIENT_METADATA),
                Arguments.of(
                        document(
                                "redirect_uris",
                                List.of("https://c.example.com/cb"),
                                "logo_uri",
                                "javascript:alert(1)"),
                        OAuthError.INVALID_CLIENT_METADATA),
                Arguments.of(
                        document(
                                "redirect_uris",
                                List.of("https://c.example.com/cb"),
                                "logo_uri",
                                "https://user@c.example.com/logo.png"),
                        OAuthError.INVALID_CLIENT_METADATA),
                Arguments.of(
                        document(
                                "redirect_uris", List.of("https://c.example.com/cb"),
                                "client_name", "x".repeat(201)),
                        OAuthError.INVALID_CLIENT_METADATA));
    }

    @ParameterizedTest
    @MethodSource("invalidDocuments")
    void given_invalidDocument_when_validated_then_rejectedWithOAuthCode(
            Map<String, Object> document, OAuthError expected) {
        // GIVEN
        // WHEN
        // THEN
        assertThatThrownBy(() -> ClientMetadataValidator.document(document, URL))
                .isInstanceOf(OAuthException.class)
                .extracting(e -> ((OAuthException) e).error())
                .isEqualTo(expected);
    }

    @Test
    void given_documentWithPrivateKeyJwt_when_validated_then_acceptedAsPublicClient() {
        // GIVEN
        Map<String, Object> document = new HashMap<>();
        document.put("client_id", URL);
        document.put("client_name", "ChatGPT");
        document.put(
                "redirect_uris", List.of("https://chatgpt.com/connector_platform_oauth_redirect"));
        document.put("token_endpoint_auth_method", "private_key_jwt");

        // WHEN
        ClientMetadata metadata = ClientMetadataValidator.document(document, URL);

        // THEN
        assertThat(metadata.clientName()).isEqualTo("ChatGPT");
    }

    @Test
    void given_documentForAnotherUrlOrWithoutName_when_validated_then_rejected() {
        // GIVEN
        Map<String, Object> otherId =
                Map.of(
                        "client_id", "https://evil.example.com/client.json",
                        "client_name", "X",
                        "redirect_uris", List.of("https://evil.example.com/cb"));
        Map<String, Object> noName =
                Map.of("client_id", URL, "redirect_uris", List.of("https://chatgpt.com/cb"));

        // WHEN
        // THEN
        assertThatThrownBy(() -> ClientMetadataValidator.document(otherId, URL))
                .isInstanceOf(OAuthException.class);
        assertThatThrownBy(() -> ClientMetadataValidator.document(noName, URL))
                .isInstanceOf(OAuthException.class);
    }

    /** A document for {@link #URL} named "Client" with the given extra or replaced fields. */
    private static Map<String, Object> document(Object... fields) {
        Map<String, Object> document = new HashMap<>();
        document.put("client_id", URL);
        document.put("client_name", "Client");

        for (int i = 0; i < fields.length; i += 2) {
            document.put((String) fields[i], fields[i + 1]);
        }

        return document;
    }
}
