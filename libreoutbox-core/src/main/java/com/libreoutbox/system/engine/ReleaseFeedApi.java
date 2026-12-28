// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.system.engine;

import com.libreoutbox.system.model.ReleaseFeed;
import org.springframework.http.MediaType;
import org.springframework.web.service.annotation.GetExchange;

/** The published list of the latest releases ({@code libreoutbox.versions.update-url}). */
public interface ReleaseFeedApi {
    @GetExchange(accept = MediaType.APPLICATION_JSON_VALUE)
    ReleaseFeed fetch();
}
