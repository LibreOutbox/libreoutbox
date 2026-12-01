// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api;

import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.messaging.service.UnsubscribeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The public unsubscribe page linked from emails ({@code {{unsubscribeUrl}}}) and the RFC 8058
 * one-click endpoint of the {@code List-Unsubscribe} header. No authentication and no CSRF token:
 * the unguessable token in the path is the credential. {@code GET} only shows a confirmation (link
 * scanners must not unsubscribe anyone); {@code POST} unsubscribes, whatever its body.
 */
@Tag(name = "Email links")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/u")
@RequiredArgsConstructor
public class UnsubscribeController {
    private static final String TITLE = "Unsubscribe";
    private static final String FORM =
            "<form method=\"post\"><button type=\"submit\">Unsubscribe</button></form>";

    private final UnsubscribeService unsubscribes;

    @Operation(summary = "Unsubscribe confirmation page")
    @ApiResponse(
            responseCode = "200",
            description = "Confirmation page with a form",
            content = @Content(mediaType = MediaType.TEXT_HTML_VALUE))
    @ApiResponse(
            responseCode = "404",
            description = "Unknown link",
            content = @Content(mediaType = MediaType.TEXT_HTML_VALUE))
    @PreAuthorize("permitAll()")
    @GetMapping(value = "/{token}", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> confirm(@PathVariable String token) {
        return unsubscribes
                .senderName(token)
                .map(sender ->
                        PublicResponses.page(
                                HttpStatus.OK,
                                TITLE,
                                FORM,
                                "Do you want to stop receiving marketing emails from "
                                        + senderLabel(sender)
                                        + "?"))
                .orElseGet(UnsubscribeController::unknownLink);
    }

    @Operation(
            summary = "Unsubscribe (RFC 8058 one-click)",
            description =
                    "Withdraws the contact's marketing consent. Idempotent; accepts the form post"
                            + " of the confirmation page and List-Unsubscribe=One-Click bodies.")
    @ApiResponse(
            responseCode = "200",
            description = "Unsubscribed",
            content = @Content(mediaType = MediaType.TEXT_HTML_VALUE))
    @ApiResponse(
            responseCode = "404",
            description = "Unknown link",
            content = @Content(mediaType = MediaType.TEXT_HTML_VALUE))
    @PreAuthorize("permitAll()")
    @PostMapping(value = "/{token}", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> unsubscribe(@PathVariable String token) {
        Optional<String> sender = unsubscribes.unsubscribe(token);

        return sender.map(name ->
                        PublicResponses.page(
                                HttpStatus.OK,
                                "You are unsubscribed",
                                "",
                                "You will no longer receive marketing emails from "
                                        + senderLabel(name)
                                        + ".",
                                "Emails you need for using a service, such as receipts, may still"
                                        + " be sent."))
                .orElseGet(UnsubscribeController::unknownLink);
    }

    private static ResponseEntity<String> unknownLink() {
        return PublicResponses.page(
                HttpStatus.NOT_FOUND,
                "Link not valid",
                "",
                "This unsubscribe link is not valid. Use the link from a recent email.");
    }

    private static String senderLabel(String name) {
        return name.isBlank() ? "this sender" : name;
    }
}
