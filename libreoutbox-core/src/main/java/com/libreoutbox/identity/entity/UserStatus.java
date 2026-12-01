// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.entity;

/** Account state; disabled users cannot sign in and their sessions are rejected. */
public enum UserStatus {
    ACTIVE,
    DISABLED
}
