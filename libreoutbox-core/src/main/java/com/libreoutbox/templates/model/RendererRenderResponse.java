// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.model;

import java.util.List;

/** The renderer's results, one per request item, in request order. */
public record RendererRenderResponse(List<RendererItemResult> items) {}
