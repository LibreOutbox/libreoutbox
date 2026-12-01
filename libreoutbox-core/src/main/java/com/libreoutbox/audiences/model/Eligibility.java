// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.model;

/** The outcome of evaluating an audience definition for one contact. */
public enum Eligibility {
    /** The contact does not satisfy the predicate. */
    NOT_MATCHED,
    /** The contact matches and may receive marketing email. */
    ELIGIBLE,
    /** The contact matches but withdrew its marketing consent. */
    UNSUBSCRIBED,
    /** The contact matches but its address is suppressed, bounced or complained. */
    SUPPRESSED
}
