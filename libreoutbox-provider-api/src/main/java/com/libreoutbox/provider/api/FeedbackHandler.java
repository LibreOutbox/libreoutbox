// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

import java.util.List;

/**
 * Turns a provider's webhook call into normalized {@link FeedbackEvent}s. LibreOutbox has already
 * identified the connection by the unguessable token in the webhook URL, limited the body size and
 * rate; the handler additionally verifies the provider's own authenticity proof (signature, shared
 * token or basic auth) when the connection has one configured, and parses the body.
 *
 * <p>Parsers are pure functions of their input: they must not store anything, call the network or
 * log the body (it contains addresses).
 */
public interface FeedbackHandler {
    /** Optional network verification and handshake before pure parsing, outside transactions. */
    default List<FeedbackEvent> receive(EmailConnection connection, FeedbackRequest request)
            throws FeedbackRejectedException {
        return parse(connection, request);
    }

    /**
     * Verifies and parses one webhook call. Events without a normalized meaning are skipped.
     *
     * @throws FeedbackRejectedException when the call is not authentic or not a valid payload
     */
    List<FeedbackEvent> parse(EmailConnection connection, FeedbackRequest request)
            throws FeedbackRejectedException;
}
