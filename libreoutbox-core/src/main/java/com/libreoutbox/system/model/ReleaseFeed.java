// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.system.model;

import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * The published release list: the latest release by component name ({@code server}, {@code
 * dashboard}, {@code renderer}). Untrusted until {@link Release#isValid()}.
 */
public record ReleaseFeed(@Nullable Map<String, Release> components) {}
