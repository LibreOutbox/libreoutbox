// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.engine;

import com.libreoutbox.templates.model.RendererRenderRequest;
import com.libreoutbox.templates.model.RendererRenderResponse;
import com.libreoutbox.templates.model.RendererValidateRequest;
import com.libreoutbox.templates.model.RendererValidation;
import com.libreoutbox.templates.model.RendererVersion;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;
import org.springframework.web.util.UriBuilderFactory;

/**
 * The renderer service API (declarative HTTP interface, see the renderer's {@code openapi.yaml}).
 * Every call takes the replica to call as a {@link UriBuilderFactory} holding its base URL.
 */
@HttpExchange(accept = MediaType.APPLICATION_JSON_VALUE)
public interface RendererApi {
    /** Validates a template and reports the variables and partials it uses. */
    @PostExchange(url = "/v1/validate", contentType = MediaType.APPLICATION_JSON_VALUE)
    RendererValidation validate(
            UriBuilderFactory replica, @RequestBody RendererValidateRequest request);

    /** Renders a template for up to 1,000 recipients. */
    @PostExchange(url = "/v1/render", contentType = MediaType.APPLICATION_JSON_VALUE)
    RendererRenderResponse render(
            UriBuilderFactory replica, @RequestBody RendererRenderRequest request);

    /** Readiness of a replica; fails with an HTTP error when it is not ready. */
    @GetExchange("/health/ready")
    void ready(UriBuilderFactory replica);

    /** The release a replica runs; fails with 404 when it does not expose it. */
    @GetExchange("/v1/version")
    RendererVersion version(UriBuilderFactory replica);
}
