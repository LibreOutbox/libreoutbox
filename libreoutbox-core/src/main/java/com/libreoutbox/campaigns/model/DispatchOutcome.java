// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.model;

/** Result of dispatching one recipient: continue with the next one, or stop the batch. */
public enum DispatchOutcome {
    CONTINUE,
    STOP
}
