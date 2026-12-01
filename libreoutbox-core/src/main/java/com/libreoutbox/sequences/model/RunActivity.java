// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.model;

import java.time.Instant;
import java.util.UUID;

/** A run of a contact with its sequence's key and name, for the contact activity timeline. */
public record RunActivity(
        UUID runId,
        UUID sequenceId,
        String sequenceKey,
        String sequenceName,
        RunStatus status,
        String currentStep,
        Instant startedAt,
        Instant endedAt,
        String exitReason) {}
