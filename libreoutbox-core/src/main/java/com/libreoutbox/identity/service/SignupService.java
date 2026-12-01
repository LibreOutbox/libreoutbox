// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.service;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.identity.api.dto.SignupRequest;
import com.libreoutbox.identity.entity.Installation;
import com.libreoutbox.identity.entity.User;
import com.libreoutbox.identity.repository.InstallationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Self sign-up, disabled by default; new users join workspaces by invitation or create their own.
 */
@Service
@RequiredArgsConstructor
public class SignupService {
    private final LibreOutboxProperties properties;
    private final InstallationRepository installations;
    private final UserService users;

    @Transactional
    public User signup(SignupRequest request) {
        if (!properties.identity().signupEnabled()) {
            throw ApiException.forbidden("Sign-up is disabled on this server.");
        }

        boolean setupDone =
                installations
                        .findById(Installation.SINGLETON_ID)
                        .map(i -> i.getSetupCompletedAt() != null)
                        .orElse(false);

        if (!setupDone) {
            throw new ApiException(
                    ErrorCode.SETUP_REQUIRED, ErrorCode.SETUP_REQUIRED.defaultMessage());
        }

        return users.register(request.email(), request.password(), request.displayName());
    }
}
