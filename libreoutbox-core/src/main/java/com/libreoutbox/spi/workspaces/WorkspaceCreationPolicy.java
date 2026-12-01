// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.spi.workspaces;

import java.util.UUID;

/**
 * Decides whether a user may create another workspace, and which billing reference the new
 * workspace belongs to. The default allows everything and uses the creator as billing reference;
 * the hosted edition checks the plan's workspace allowance.
 */
public interface WorkspaceCreationPolicy {
    /**
     * Evaluates whether the user may create a workspace.
     *
     * @param userId the creating user
     * @param ownedWorkspaces how many workspaces the user already owns
     * @return the decision; a denied decision carries a message safe to show to the user
     */
    Decision evaluate(UUID userId, long ownedWorkspaces);

    /** Outcome of {@link #evaluate}. */
    record Decision(boolean allowed, String billingRef, String message) {
        public static Decision allow(String billingRef) {
            return new Decision(true, billingRef, null);
        }

        public static Decision deny(String message) {
            return new Decision(false, null, message);
        }
    }
}
