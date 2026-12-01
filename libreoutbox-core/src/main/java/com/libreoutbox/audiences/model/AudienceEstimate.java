// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.model;

/**
 * How many contacts an audience definition reaches. {@code matched} contacts satisfy the predicate;
 * each of them is either eligible or excluded because it is unsubscribed or because its address is
 * suppressed (or bounced or complained), so {@code matched = eligible + excludedUnsubscribed +
 * excludedSuppressed}.
 */
public record AudienceEstimate(
        long matched, long eligible, long excludedUnsubscribed, long excludedSuppressed) {}
