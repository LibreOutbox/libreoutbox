// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.policy;

import com.libreoutbox.sequences.model.Reentry;
import java.util.function.BooleanSupplier;

/** Decides whether a contact may enter a sequence, given its earlier runs of that sequence. */
public final class ReentryPolicy {
    private ReentryPolicy() {}

    /**
     * Whether the reentry policy lets the contact start a new run.
     *
     * @param anyRun whether the contact ever had a run of the sequence (queried only for {@code
     *     ONCE})
     * @param openRun whether the contact has an active or waiting run (queried only for {@code
     *     AFTER_COMPLETION})
     */
    public static boolean permits(
            Reentry reentry, BooleanSupplier anyRun, BooleanSupplier openRun) {
        return switch (reentry) {
            case ONCE -> !anyRun.getAsBoolean();
            case AFTER_COMPLETION -> !openRun.getAsBoolean();
            case CONCURRENT -> true;
        };
    }
}
