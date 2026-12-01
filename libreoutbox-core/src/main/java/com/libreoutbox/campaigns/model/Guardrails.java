// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.model;

/**
 * Auto-pause thresholds of a campaign.
 *
 * @param maxHardBounceRate pause when hard bounces per submitted message exceed it
 * @param maxComplaintRate pause when complaints per submitted message exceed it
 * @param minimumSubmitted messages that must be submitted before the rates are checked
 */
public record Guardrails(double maxHardBounceRate, double maxComplaintRate, int minimumSubmitted) {}
