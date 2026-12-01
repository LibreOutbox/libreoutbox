// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.model;

/** How often the runs of a sequence reached a step with an outcome. */
public record StepOutcomeCount(String stepKey, StepType type, StepOutcome outcome, long count) {}
