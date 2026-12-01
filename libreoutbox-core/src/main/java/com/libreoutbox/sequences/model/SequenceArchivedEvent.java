// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.model;

import java.util.UUID;

/** A sequence was archived; its open runs were cancelled in the same transaction. */
public record SequenceArchivedEvent(UUID workspaceId, UUID sequenceId) {}
