// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

/**
 * The host's outbound destination policy (SSRF protection), supplied by LibreOutbox. Providers that
 * connect to user-configured hosts ({@link SettingType#HOSTNAME} settings) must check the host
 * immediately before every connection.
 */
@FunctionalInterface
public interface OutboundDestinations {
    /**
     * Fails when the host must not be contacted (private, loopback or reserved addresses when the
     * server forbids them) or cannot be resolved.
     */
    void requireAllowed(String host) throws DestinationRejectedException;

    /** A destination the policy refused. */
    final class DestinationRejectedException extends Exception {
        private static final long serialVersionUID = 1L;

        private final boolean unresolvable;

        public DestinationRejectedException(boolean unresolvable) {
            super(unresolvable ? "The host cannot be resolved" : "The host is not allowed");
            this.unresolvable = unresolvable;
        }

        /** Whether the host could not be resolved (temporary) rather than being forbidden. */
        public boolean unresolvable() {
            return unresolvable;
        }
    }
}
