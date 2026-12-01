// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.service;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.identity.api.dto.SetupRequest;
import com.libreoutbox.identity.api.dto.SetupStatusResponse;
import com.libreoutbox.identity.entity.Installation;
import com.libreoutbox.identity.entity.User;
import com.libreoutbox.identity.repository.InstallationRepository;
import com.libreoutbox.workspaces.service.WorkspaceService;
import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * First-run setup. Exactly one request can complete it: the installation row is locked and checked
 * inside the transaction. The request must present the current setup code ({@link
 * SetupCodeService}); wrong codes are rate limited per client address and per installation.
 */
@Service
@RequiredArgsConstructor
public class SetupService {
    private final InstallationRepository installations;
    private final SetupCodeService codes;
    private final LoginThrottleService throttle;
    private final UserService users;
    private final WorkspaceService workspaces;
    private final LibreOutboxProperties properties;
    private final Clock clock;

    @Transactional(readOnly = true)
    public SetupStatusResponse status() {
        boolean required =
                installations
                        .findById(Installation.SINGLETON_ID)
                        .map(installation -> installation.getSetupCompletedAt() == null)
                        .orElse(true);

        return new SetupStatusResponse(required, properties.identity().signupEnabled());
    }

    @Transactional
    public User complete(SetupRequest request, String clientAddress) {
        Installation installation =
                installations
                        .lockSingleton()
                        .orElseThrow(
                                () -> new IllegalStateException("Installation row is missing"));

        if (installation.getSetupCompletedAt() != null) {
            throw new ApiException(
                    ErrorCode.SETUP_COMPLETED, ErrorCode.SETUP_COMPLETED.defaultMessage());
        }

        verifySetupCode(installation, request.setupCode(), clientAddress);

        User owner = users.register(request.email(), request.password(), request.displayName());
        workspaces.create(owner.getId(), request.workspaceName(), request.timezone());
        installation.setSetupCompletedAt(clock.instant());
        codes.invalidate(installation);

        return owner;
    }

    private void verifySetupCode(Installation installation, String code, String clientAddress) {
        List<String> keys = throttle.setupKeys(clientAddress);
        throttle.check(keys);

        if (!codes.matches(installation, code)) {
            throttle.recordFailure(keys);

            throw ApiException.invalidField("setupCode", "INCORRECT", "is incorrect");
        }
    }
}
