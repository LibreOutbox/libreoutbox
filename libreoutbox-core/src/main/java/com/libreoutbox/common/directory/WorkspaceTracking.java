// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.directory;

/**
 * Whether a workspace tracks opens and clicks of its emails by default, per category. A send can
 * override them (transactional API {@code tracking}); test copies are never tracked.
 *
 * @param marketingOpens track opens of marketing email
 * @param marketingClicks track clicks of marketing email
 * @param transactionalOpens track opens of transactional email
 * @param transactionalClicks track clicks of transactional email (off by default: rewriting
 *     password-reset or sign-in links lets link scanners and redirects interfere with one-time
 *     tokens)
 */
public record WorkspaceTracking(
        boolean marketingOpens,
        boolean marketingClicks,
        boolean transactionalOpens,
        boolean transactionalClicks) {
    /** The defaults of new workspaces. */
    public static final WorkspaceTracking DEFAULTS = new WorkspaceTracking(true, true, true, false);
}
