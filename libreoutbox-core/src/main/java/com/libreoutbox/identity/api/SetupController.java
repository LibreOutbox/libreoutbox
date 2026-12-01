// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.api;

import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.identity.api.dto.MeResponse;
import com.libreoutbox.identity.api.dto.SetupRequest;
import com.libreoutbox.identity.api.dto.SetupStatusResponse;
import com.libreoutbox.identity.entity.User;
import com.libreoutbox.identity.service.MeService;
import com.libreoutbox.identity.service.SessionCookies;
import com.libreoutbox.identity.service.SessionService;
import com.libreoutbox.identity.service.SetupService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** First-run setup of a new installation. */
@Tag(name = "Setup")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/setup")
@RequiredArgsConstructor
public class SetupController {
    private final SetupService setup;
    private final SessionService sessions;
    private final SessionCookies cookies;
    private final MeService me;

    @Operation(
            summary = "Whether the installation still needs first-run setup",
            description = "Stays available after setup and then reports setupRequired=false.")
    @ApiResponse(responseCode = "200", description = "Setup status")
    @PreAuthorize("permitAll()")
    @GetMapping("/status")
    public SetupStatusResponse status() {
        return setup.status();
    }

    @Operation(
            summary = "Create the first owner account and workspace",
            description =
                    "Requires the one-time setup code printed in the server log on start-up (or"
                            + " configured in LIBREOUTBOX_SETUP_CODE). Disabled once setup is"
                            + " complete.")
    @ApiResponse(responseCode = "201", description = "Set up and signed in")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid request or incorrect setup code (field setupCode, INCORRECT)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "410",
            description = "Setup is already complete (SETUP_COMPLETED)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "429",
            description = "Too many incorrect setup codes (RATE_LIMITED)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("permitAll()")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MeResponse complete(
            @Valid @RequestBody SetupRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        User owner = setup.complete(request, httpRequest.getRemoteAddr());
        cookies.write(
                httpRequest,
                httpResponse,
                sessions.create(owner.getId(), httpRequest.getHeader(HttpHeaders.USER_AGENT)));

        return me.of(owner.getId());
    }
}
