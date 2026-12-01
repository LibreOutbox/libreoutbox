// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.model;

/** Parameters of an authorization request (RFC 6749 section 4.1.1, RFC 7636, RFC 8707). */
public record AuthorizeParameters(
        String responseType,
        String clientId,
        String redirectUri,
        String scope,
        String state,
        String codeChallenge,
        String codeChallengeMethod,
        String resource) {}
