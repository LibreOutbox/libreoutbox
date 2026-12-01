// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.search.api;

import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.search.api.dto.SearchResponse;
import com.libreoutbox.search.service.SearchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Quick search across the selected workspace. */
@Tag(name = "Search")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/search")
@RequiredArgsConstructor
public class SearchController {
    private final SearchService search;

    @Operation(
            summary = "Quick search across contacts, messages, events and resources",
            description =
                    "Classifies q and runs only indexed lookups: a UUID matches the id of every"
                            + " type (and message and event ids); an email address matches contact"
                            + " email prefixes and exact message recipients; a single token"
                            + " matches key, email and name prefixes, external ids, event ids,"
                            + " correlation keys, idempotency keys and provider message ids;"
                            + " several words match campaign name prefixes. Types the caller may"
                            + " not read are left out (webhooks need sequences:read). At most"
                            + " limit hits per type, in the order contact, message, event,"
                            + " campaign, template, sequence, audience, webhook.")
    @ApiResponse(responseCode = "200", description = "The hits")
    @ApiResponse(
            responseCode = "400",
            description = "Missing or too long q",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "The caller may read none of the searched types",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize(
            "@authz.canAny('contacts:read', 'messages:read', 'events:read', 'campaigns:read',"
                    + " 'templates:read', 'sequences:read', 'audiences:read')")
    @GetMapping
    public SearchResponse search(
            @Parameter(description = "The query", required = true)
                    @RequestParam
                    @NotBlank
                    @Size(max = SearchTerm.MAX_LENGTH)
                    String q,
            @Parameter(description = "Hits per type (default 5, at most 10)")
                    @RequestParam(required = false)
                    Integer limit) {
        LibreOutboxPrincipal principal = CurrentPrincipal.get();

        return search.search(principal.workspaceId(), principal::has, q, limit);
    }
}
