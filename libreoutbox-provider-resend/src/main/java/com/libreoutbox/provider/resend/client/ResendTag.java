// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.resend.client;

/** Custom data of an email, which Resend repeats in every webhook event about it. */
public record ResendTag(String name, String value) {}
