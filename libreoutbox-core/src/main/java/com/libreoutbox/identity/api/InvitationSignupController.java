// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.api;

import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.identity.api.dto.InvitationSignupRequest;
import com.libreoutbox.identity.api.dto.MeResponse;
import com.libreoutbox.identity.entity.User;
import com.libreoutbox.identity.service.InvitationSignupService;
import com.libreoutbox.identity.service.MeService;
import com.libreoutbox.identity.service.SessionCookies;
import com.libreoutbox.identity.service.SessionService;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Account creation through an invitation. */
@Tag(name = "Invitations")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequiredArgsConstructor
public class InvitationSignupController {
    private final InvitationSignupService signups;
    private final SessionService sessions;
    private final SessionCookies cookies;
    private final MeService me;

    @Operation(summary = "Create an account for an invited email and join the workspace")
    @ApiResponse(responseCode = "201", description = "Account created, joined and signed in")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid request or email already registered",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Unknown, expired or used invitation",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("permitAll()")
    @PostMapping("/v1/invitations/register")
    @ResponseStatus(HttpStatus.CREATED)
    public MeResponse register(
            @Valid @RequestBody InvitationSignupRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        User user = signups.register(request);
        cookies.write(
                httpRequest,
                httpResponse,
                sessions.create(user.getId(), httpRequest.getHeader(HttpHeaders.USER_AGENT)));

        return me.of(user.getId());
    }
}
