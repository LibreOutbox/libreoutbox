// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

/** Value type of a connection setting. */
public enum SettingType {
    /** Free text, bounded by {@link SettingField#maxLength()}. */
    STRING,
    /**
     * A host name or IP address that LibreOutbox connects to on behalf of the workspace. It is
     * normalized to lower case and checked against the server's outbound destination policy (SSRF
     * protection) when saved and before every connection.
     */
    HOSTNAME,
    /** A whole number within {@link SettingField#min()} and {@link SettingField#max()}. */
    INTEGER,
    BOOLEAN,
    /** One of {@link SettingField#allowedValues()}. */
    ENUM
}
