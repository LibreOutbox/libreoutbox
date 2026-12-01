// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

/**
 * A setting that does not match its {@link SettingField}.
 *
 * @param field the setting name
 * @param code a stable code: {@code REQUIRED}, {@code LENGTH}, {@code RANGE}, {@code INVALID} or
 *     {@code NOT_ALLOWED} (unknown setting)
 * @param message a safe, human-readable explanation that never repeats the value
 */
public record SettingViolation(String field, String code, String message) {}
