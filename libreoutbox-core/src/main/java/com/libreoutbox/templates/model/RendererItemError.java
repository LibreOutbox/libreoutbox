// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.model;

/** Why one recipient could not be rendered: a stable {@code RENDER_*} code and a safe message. */
public record RendererItemError(String code, String message) {}
