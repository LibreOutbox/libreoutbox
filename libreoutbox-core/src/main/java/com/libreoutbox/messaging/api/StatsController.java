// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api;

import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.messaging.api.dto.StatsOverviewResponse;
import com.libreoutbox.messaging.service.MessageStatsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Sending statistics of the selected workspace. */
@Tag(name = "Stats")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/stats")
@RequiredArgsConstructor
public class StatsController {
    private final MessageStatsService stats;

    @Operation(
            summary = "Sending statistics of the last days",
            description =
                    "Distinct messages per outcome in the last `days` UTC days (including today)"
                            + " and a daily series.")
    @ApiResponse(responseCode = "200", description = "The overview")
    @ApiResponse(
            responseCode = "400",
            description = "days is outside 1-90",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('stats:read')")
    @GetMapping("/overview")
    public StatsOverviewResponse overview(
            @Parameter(description = "Number of days (1-90)")
                    @RequestParam(defaultValue = "30")
                    @Min(1)
                    @Max(90)
                    int days) {
        return stats.overview(CurrentPrincipal.workspaceId(), days);
    }
}
