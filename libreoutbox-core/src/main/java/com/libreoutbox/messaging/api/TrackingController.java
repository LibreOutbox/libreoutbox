// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api;

import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.messaging.service.TrackingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Base64;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public open and click tracking of marketing emails. The click redirect only goes to a link stored
 * with the message (looked up by token and index), never to a URL from the request, so it cannot be
 * used as an open redirect.
 */
@Slf4j
@Tag(name = "Email links")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/t")
@RequiredArgsConstructor
public class TrackingController {
    /** A transparent 1x1 GIF. */
    private static final byte[] PIXEL =
            Base64.getDecoder().decode("R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7");

    private static final int MAX_INDEX_DIGITS = 4;

    private final TrackingService tracking;

    @Operation(
            summary = "Open tracking pixel",
            description = "Always answers with the pixel, also for unknown tokens.")
    @ApiResponse(
            responseCode = "200",
            description = "A transparent 1x1 GIF",
            content = @Content(mediaType = MediaType.IMAGE_GIF_VALUE))
    @PreAuthorize("permitAll()")
    @GetMapping(value = "/o/{token}", produces = MediaType.IMAGE_GIF_VALUE)
    public ResponseEntity<byte[]> open(
            @PathVariable String token,
            @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
        try {
            tracking.recordOpen(token, userAgent);
        } catch (RuntimeException exception) {
            // The image must render even when recording fails; the open is lost.
            log.warn("Recording an open failed: {}", exception.getClass().getName());
        }

        return ResponseEntity.ok()
                .headers(PublicResponses.headers(PublicResponses.RESOURCE_POLICY))
                .contentType(MediaType.IMAGE_GIF)
                .body(PIXEL);
    }

    @Operation(summary = "Click tracking redirect")
    @ApiResponse(responseCode = "302", description = "Redirect to the link of the email")
    @ApiResponse(
            responseCode = "404",
            description = "Unknown token or link",
            content = @Content(mediaType = MediaType.TEXT_HTML_VALUE))
    @PreAuthorize("permitAll()")
    @GetMapping("/c/{token}/{index}")
    public ResponseEntity<String> click(@PathVariable String token, @PathVariable String index) {
        Optional<String> target =
                parseIndex(index).flatMap(value -> tracking.recordClick(token, value));

        if (target.isEmpty()) {
            return PublicResponses.page(
                    HttpStatus.NOT_FOUND,
                    "Link not valid",
                    "",
                    "This link is not valid. Use the link from a recent email.");
        }

        HttpHeaders headers = PublicResponses.headers(PublicResponses.RESOURCE_POLICY);
        headers.set(HttpHeaders.LOCATION, target.get());

        return new ResponseEntity<>(headers, HttpStatus.FOUND);
    }

    private static Optional<Integer> parseIndex(String index) {
        if (index.isEmpty()
                || index.length() > MAX_INDEX_DIGITS
                || !index.chars().allMatch(c -> c >= '0' && c <= '9')) {
            return Optional.empty();
        }

        return Optional.of(Integer.parseInt(index));
    }
}
