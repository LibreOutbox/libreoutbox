// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.model;

import org.jspecify.annotations.Nullable;

/** The release a renderer replica runs. */
public record RendererVersion(@Nullable String version) {}
