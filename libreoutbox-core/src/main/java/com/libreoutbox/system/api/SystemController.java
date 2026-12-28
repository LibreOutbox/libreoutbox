// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.system.api;

import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.system.api.dto.SystemVersionsResponse;
import com.libreoutbox.system.service.SystemVersionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Information about the installation itself. */
@Tag(name = "System")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/system")
@RequiredArgsConstructor
public class SystemController {
    private final SystemVersionService versions;

    @Operation(
            summary = "Get the component versions",
            description =
                    "The running and the latest version of the server, the dashboard and the"
                            + " renderer, for signed-in owners and admins (system:read). The"
                            + " server version is that of the node that answers. Operators turn"
                            + " this off with LIBREOUTBOX_VERSIONS_ENABLED (enabled is then false)"
                            + " and only the check for new releases with"
                            + " LIBREOUTBOX_VERSIONS_UPDATE_CHECK.")
    @ApiResponse(responseCode = "200", description = "The component versions")
    @PreAuthorize("@authz.can('system:read')")
    @GetMapping("/versions")
    public SystemVersionsResponse versions() {
        return versions.versions();
    }
}
