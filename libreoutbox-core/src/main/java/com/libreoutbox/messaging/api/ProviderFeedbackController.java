// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api;

import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.messaging.api.dto.FeedbackReceivedResponse;
import com.libreoutbox.messaging.config.FeedbackProperties;
import com.libreoutbox.messaging.service.FeedbackIngestion;
import com.libreoutbox.provider.api.FeedbackRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public webhook endpoint for provider feedback (deliveries, bounces, complaints, engagement). The
 * unguessable token in the path identifies the provider; the provider additionally proves
 * authenticity where it can (signature, shared token or basic auth). Bodies are size-limited and
 * never logged; the path is excluded from HTTP logging because it carries the token.
 */
@Tag(name = "Provider feedback")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/provider-feedback")
@RequiredArgsConstructor
public class ProviderFeedbackController {
    private final FeedbackIngestion ingestion;
    private final FeedbackProperties properties;

    @Operation(
            summary = "Receive a provider feedback webhook",
            description =
                    "Called by the email provider with the URL issued for a provider. The body is"
                            + " the provider's own webhook payload.")
    @ApiResponse(responseCode = "200", description = "Stored (redelivered events are ignored)")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid payload",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "401",
            description = "The provider's authenticity proof is missing or wrong",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Unknown webhook URL",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "413",
            description = "Body too large",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "429",
            description = "Too many calls for this provider",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "503",
            description = "Feedback verification temporarily unavailable",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("permitAll()")
    @PostMapping("/{token}")
    public FeedbackReceivedResponse receive(
            @Parameter(description = "The provider's webhook token") @PathVariable String token,
            HttpServletRequest request)
            throws IOException {
        return new FeedbackReceivedResponse(
                ingestion.ingest(token, new FeedbackRequest(headers(request), body(request))));
    }

    private byte[] body(HttpServletRequest request) throws IOException {
        int limit = properties.maxBodyBytes();

        if (request.getContentLengthLong() > limit) {
            throw tooLarge();
        }

        try (InputStream input = request.getInputStream()) {
            byte[] body = input.readNBytes(limit + 1);

            if (body.length > limit) {
                throw tooLarge();
            }

            return body;
        }
    }

    private static ApiException tooLarge() {
        return new ApiException(
                ErrorCode.PAYLOAD_TOO_LARGE, ErrorCode.PAYLOAD_TOO_LARGE.defaultMessage());
    }

    private static Map<String, List<String>> headers(HttpServletRequest request) {
        Map<String, List<String>> headers = new LinkedHashMap<>();

        for (String name : Collections.list(request.getHeaderNames())) {
            headers.put(name, Collections.list(request.getHeaders(name)));
        }

        return headers;
    }
}
