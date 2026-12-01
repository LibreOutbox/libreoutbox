// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api;

import com.libreoutbox.common.api.CursorRequest;
import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.messaging.api.dto.MessageAcceptedResponse;
import com.libreoutbox.messaging.api.dto.MessageDetailResponse;
import com.libreoutbox.messaging.api.dto.MessagePreviewResponse;
import com.libreoutbox.messaging.api.dto.MessageResponse;
import com.libreoutbox.messaging.api.dto.SendMessageRequest;
import com.libreoutbox.messaging.model.MessageFilter;
import com.libreoutbox.messaging.model.MessageOrigin;
import com.libreoutbox.messaging.model.MessageStatus;
import com.libreoutbox.messaging.service.MessagePreviewService;
import com.libreoutbox.messaging.service.MessageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Transactional email of the selected workspace: sending, listing and cancelling messages. */
@Tag(name = "Messages")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/messages")
@RequiredArgsConstructor
public class MessageController {
    /**
     * Keeps the preview's HTML data inside JSON: never cached, never sniffed as HTML, never
     * rendered or framed as a page if a browser opens the URL directly.
     */
    static final String PREVIEW_CONTENT_SECURITY_POLICY =
            "default-src 'none'; frame-ancestors 'none'; sandbox";

    private final MessageService messages;
    private final MessagePreviewService previews;

    @Operation(
            summary = "Send a transactional email",
            description =
                    "Renders the published template for the contact and queues it. Suppressed"
                            + " addresses and marketing templates for unsubscribed contacts are"
                            + " accepted with status SUPPRESSED and never sent.")
    @ApiResponse(responseCode = "202", description = "Accepted (QUEUED or SUPPRESSED)")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid fields or the template could not be rendered",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "402",
            description = "The workspace's email allowance is exhausted (USAGE_LIMIT_REACHED)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "The contact id does not exist",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "The idempotency key was used with a different request",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "412",
            description =
                    "The template does not exist or is unpublished, or there is no usable"
                            + " provider",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('messages:send')")
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public MessageAcceptedResponse send(@Valid @RequestBody SendMessageRequest request) {
        return messages.send(CurrentPrincipal.workspaceId(), request);
    }

    @Operation(
            summary = "List and search messages, newest first",
            description =
                    "Every filter is an exact match or a creation-time range on an indexed column;"
                            + " q matches the message id, idempotency key, provider message id,"
                            + " origin reference (such as a sequence step or client correlation"
                            + " id) or, for an email address, the normalized recipient. from and"
                            + " to bound the creation time, which is also the sort order."
                            + " Cursor-paged (messages grow with every send, so pages are not"
                            + " counted): pass page.nextCursor as cursor to get the next page.")
    @ApiResponse(responseCode = "200", description = "A page of messages (without content)")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid filter or cursor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('messages:read')")
    @GetMapping
    public PageResponse<MessageResponse> list(
            @Parameter(
                            description =
                                    "Message id, idempotency key, provider message id, origin"
                                            + " reference or recipient address (exact)")
                    @RequestParam(required = false)
                    @Size(max = SearchTerm.MAX_LENGTH)
                    String q,
            @Parameter(description = "Only messages in this status") @RequestParam(required = false)
                    MessageStatus status,
            @Parameter(description = "Only messages of this contact")
                    @RequestParam(required = false)
                    UUID contactId,
            @Parameter(description = "Only messages of this campaign")
                    @RequestParam(required = false)
                    UUID campaignId,
            @Parameter(description = "Only messages of the template with this key")
                    @RequestParam(required = false)
                    @Size(max = 100)
                    String templateKey,
            @Parameter(description = "Only messages from this origin")
                    @RequestParam(required = false)
                    MessageOrigin origin,
            @Parameter(description = "Only messages created at or after this instant (ISO-8601)")
                    @RequestParam(required = false)
                    Instant from,
            @Parameter(description = "Only messages created before this instant (ISO-8601)")
                    @RequestParam(required = false)
                    Instant to,
            @ParameterObject @Valid CursorRequest paging) {
        MessageFilter filter =
                new MessageFilter(
                        SearchTerm.of(q).orElse(null),
                        status,
                        contactId,
                        campaignId,
                        templateKey,
                        origin,
                        from,
                        to);

        return messages.list(CurrentPrincipal.workspaceId(), filter, paging);
    }

    @Operation(summary = "Get a message with its delivery attempts and lifecycle events")
    @ApiResponse(responseCode = "200", description = "The message (without content)")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('messages:read')")
    @GetMapping("/{id}")
    public MessageDetailResponse get(@PathVariable UUID id) {
        return messages.get(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(
            summary = "Preview a sent message without tracking",
            description =
                    "Renders the message's pinned template revision again with its stored render"
                            + " data and the contact's current attributes, through the sandboxed"
                            + " renderer, with tracking disabled: no open pixel, links keep their"
                            + " original destinations, the unsubscribe link is inert and no token"
                            + " or event is created. links lists the destinations and flags those"
                            + " that look one-time or personal (warn before opening them). Render"
                            + " data is kept for sent messages until the content retention"
                            + " (libreoutbox.delivery.content-retention) clears it. The response"
                            + " is never cached; show the HTML only in a sandboxed iframe"
                            + " without scripts.")
    @ApiResponse(responseCode = "200", description = "The rendered message")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found (also for messages of another workspace)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "410",
            description =
                    "MESSAGE_CONTENT_EXPIRED: the render data was cleared (retention or erasure,"
                            + " or the message was never sent), the contact was erased or the"
                            + " template deleted",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "503",
            description = "The template renderer is temporarily unavailable",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('messages:read')")
    @GetMapping(value = "/{id}/preview", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<MessagePreviewResponse> preview(@PathVariable UUID id) {
        MessagePreviewResponse preview = previews.preview(CurrentPrincipal.workspaceId(), id);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore().cachePrivate())
                .header(HttpHeaders.PRAGMA, "no-cache")
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", PREVIEW_CONTENT_SECURITY_POLICY)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"preview.json\"")
                .body(preview);
    }

    @Operation(
            summary = "Cancel a queued message",
            description = "Also cancels a message waiting for a retry.")
    @ApiResponse(responseCode = "200", description = "The cancelled message")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "The message is being sent or is final",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('messages:send')")
    @PostMapping("/{id}/cancel")
    public MessageResponse cancel(@PathVariable UUID id) {
        return messages.cancel(CurrentPrincipal.workspaceId(), id);
    }
}
