// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.api;

import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.identity.api.dto.ChangePasswordRequest;
import com.libreoutbox.identity.api.dto.LoginRequest;
import com.libreoutbox.identity.api.dto.MeResponse;
import com.libreoutbox.identity.api.dto.SignupRequest;
import com.libreoutbox.identity.api.dto.UpdateProfileRequest;
import com.libreoutbox.identity.entity.User;
import com.libreoutbox.identity.service.AuthService;
import com.libreoutbox.identity.service.MeService;
import com.libreoutbox.identity.service.SessionCookies;
import com.libreoutbox.identity.service.SessionService;
import com.libreoutbox.identity.service.SignupService;
import com.libreoutbox.identity.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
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
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Sign-in, sign-out and the signed-in user's account. */
@Tag(name = "Authentication")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService auth;
    private final SessionService sessions;
    private final SessionCookies cookies;
    private final UserService users;
    private final SignupService signup;
    private final MeService me;

    @Operation(summary = "Sign in with email and password")
    @ApiResponse(responseCode = "200", description = "Signed in; the session cookie is set")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid request",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "401",
            description = "Wrong email or password",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "429",
            description = "Too many failed attempts",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("permitAll()")
    @PostMapping("/login")
    public MeResponse login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        AuthService.SignedIn signedIn =
                auth.login(
                        request.email(),
                        request.password(),
                        httpRequest.getRemoteAddr(),
                        httpRequest.getHeader(HttpHeaders.USER_AGENT));
        sessions.revoke(SessionCookies.read(httpRequest));
        cookies.write(httpRequest, httpResponse, signedIn.sessionToken());

        return me.of(signedIn.user().getId());
    }

    @Operation(summary = "Create an account (only when sign-up is enabled)")
    @ApiResponse(responseCode = "201", description = "Account created and signed in")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid request or email taken",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Sign-up is disabled",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("permitAll()")
    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public MeResponse signup(
            @Valid @RequestBody SignupRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        User user = signup.signup(request);
        cookies.write(
                httpRequest,
                httpResponse,
                sessions.create(user.getId(), httpRequest.getHeader(HttpHeaders.USER_AGENT)));

        return me.of(user.getId());
    }

    @Operation(summary = "Sign out and revoke the current session")
    @ApiResponse(responseCode = "204", description = "Signed out")
    @PreAuthorize("permitAll()")
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        sessions.revoke(SessionCookies.read(httpRequest));
        cookies.clear(httpRequest, httpResponse);
    }

    @Operation(summary = "The signed-in user and their workspaces")
    @ApiResponse(responseCode = "200", description = "The signed-in user")
    @ApiResponse(
            responseCode = "401",
            description = "Not signed in",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.isUser()")
    @GetMapping("/me")
    public MeResponse me() {
        return me.of(CurrentPrincipal.userId());
    }

    @Operation(summary = "Update the signed-in user's profile")
    @ApiResponse(responseCode = "200", description = "Updated")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid request",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.isUser()")
    @PatchMapping("/me")
    public MeResponse updateProfile(@Valid @RequestBody UpdateProfileRequest request) {
        users.updateProfile(CurrentPrincipal.userId(), request.displayName());

        return me.of(CurrentPrincipal.userId());
    }

    @Operation(summary = "Change the password; every other session is signed out")
    @ApiResponse(responseCode = "204", description = "Password changed")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid request or wrong current password",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.isUser()")
    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(
            @Valid @RequestBody ChangePasswordRequest request, HttpServletRequest httpRequest) {
        users.changePassword(
                CurrentPrincipal.userId(), request.currentPassword(), request.newPassword());
        sessions.revokeAll(CurrentPrincipal.userId(), SessionCookies.read(httpRequest));
    }

    @Operation(summary = "Issue the CSRF cookie (XSRF-TOKEN) for browser clients")
    @ApiResponse(responseCode = "204", description = "The cookie is set")
    @PreAuthorize("permitAll()")
    @GetMapping("/csrf")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void csrf(@Parameter(hidden = true) CsrfToken token) {
        // Resolving the token parameter makes Spring Security write the cookie.
        token.getToken();
    }
}
