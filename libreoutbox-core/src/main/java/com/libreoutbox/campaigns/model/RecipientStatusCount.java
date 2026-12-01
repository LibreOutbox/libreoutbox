// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.model;

/** Number of a campaign's recipients in one status. */
public record RecipientStatusCount(RecipientStatus status, long recipients) {}
