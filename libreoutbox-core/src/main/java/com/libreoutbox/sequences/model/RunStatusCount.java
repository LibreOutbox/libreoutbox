// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.model;

/** The number of runs of a sequence with a status. */
public record RunStatusCount(RunStatus status, long count) {}
