// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.model;

import com.libreoutbox.common.security.PrincipalType;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A contact unsubscribed from marketing email (or was unsubscribed by a complaint). Published
 * inside the transaction that made the change, so listeners can join it ({@code @EventListener}) or
 * react after commit ({@code @TransactionalEventListener}).
 *
 * @param source who withdrew the consent; recorded as {@code source} of the {@code
 *     contact.unsubscribed} event, so integrations can tell their own changes from others
 * @param messageId the email that prompted it, or {@code null} when unknown
 */
public record ContactUnsubscribedEvent(
        UUID workspaceId, UUID contactId, Source source, @Nullable UUID messageId) {
    /** An unsubscribe that no known email prompted. */
    public ContactUnsubscribedEvent(UUID workspaceId, UUID contactId, Source source) {
        this(workspaceId, contactId, source, null);
    }

    /** Who withdrew a contact's marketing consent. */
    public enum Source {
        /** A REST API call with an API key (a contact update). */
        API,
        /** An MCP tool call of an OAuth client acting for a user. */
        MCP,
        /** A signed-in user in the dashboard (session-authenticated REST API). */
        DASHBOARD,
        /** A sequence's {@code UPDATE_CONTACT} step. */
        SEQUENCE,
        /** The recipient, through LibreOutbox's unsubscribe link or one-click request. */
        UNSUBSCRIBE,
        /** The provider reported an unsubscribe. */
        PROVIDER,
        /** A spam complaint. */
        COMPLAINT;

        /** The source of a change made by an authenticated caller of the REST API or MCP. */
        public static Source of(PrincipalType caller) {
            return switch (caller) {
                case API_KEY -> API;
                case OAUTH_CLIENT -> MCP;
                case USER -> DASHBOARD;
            };
        }
    }
}
