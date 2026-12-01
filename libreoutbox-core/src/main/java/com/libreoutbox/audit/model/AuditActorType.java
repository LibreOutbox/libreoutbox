// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audit.model;

/** Who performed an audited action. */
public enum AuditActorType {
    /** A signed-in person. */
    USER,
    /** An API key. */
    API_KEY,
    /** An MCP client (OAuth) acting for a person. */
    OAUTH_CLIENT,
    /** LibreOutbox itself (background jobs, automatic changes). */
    SYSTEM
}
