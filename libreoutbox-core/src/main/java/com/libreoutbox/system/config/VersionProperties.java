// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.system.config;

import com.libreoutbox.common.config.LibreOutboxProperties;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Component versions shown to workspace owners and admins ({@code libreoutbox.versions.*}).
 *
 * @param enabled report versions at all; when off, the API returns none and nothing is fetched.
 *     Turn it off where workspace owners are not the operators, such as a hosted service
 * @param updateCheck fetch the latest releases from {@code updateUrl}, at most once a day per node
 *     and only when someone asks for the versions; the request carries no installation data
 * @param updateUrl the document listing the latest release of each component, replaceable by a
 *     mirror
 */
@Validated
@ConfigurationProperties(prefix = "libreoutbox.versions")
public record VersionProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("true") boolean updateCheck,
        @DefaultValue("https://libreoutbox.com/versions.json")
                @NotNull
                @Pattern(regexp = LibreOutboxProperties.ABSOLUTE_HTTP_URL)
                String updateUrl) {}
