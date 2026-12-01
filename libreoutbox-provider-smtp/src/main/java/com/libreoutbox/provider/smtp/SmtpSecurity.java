// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.smtp;

/** Transport security of an SMTP connection. */
public enum SmtpSecurity {
    /** Plain connection upgraded with STARTTLS; the upgrade is required, never optional. */
    STARTTLS,
    /** Implicit TLS from the first byte (SMTPS, usually port 465). */
    TLS,
    /** No encryption; only sensible for local mail catchers. */
    NONE
}
