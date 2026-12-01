// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.engine;

import com.libreoutbox.common.security.Permission;
import java.lang.reflect.Method;
import java.util.EnumSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * Reads the permissions a tool needs from its {@code @PreAuthorize("@authz.can('...')")}
 * expression, the same annotation that enforces them, so the scope challenge and the error hints
 * can never disagree with the enforcement. Alternatives ({@code @authz.canAny(...)}) name no single
 * required permission and yield none.
 */
public final class McpToolPermissions {
    private static final Pattern CAN = Pattern.compile("@authz\\.can\\('([a-z-]+:[a-z-]+)'\\)");

    private McpToolPermissions() {}

    /** The permissions named by the method's {@code @PreAuthorize}; empty when there is none. */
    public static Set<Permission> of(Method method) {
        PreAuthorize annotation =
                AnnotatedElementUtils.findMergedAnnotation(method, PreAuthorize.class);
        Set<Permission> permissions = EnumSet.noneOf(Permission.class);

        if (annotation == null) {
            return permissions;
        }

        Matcher matcher = CAN.matcher(annotation.value());

        while (matcher.find()) {
            String value = matcher.group(1);
            permissions.add(
                    Permission.fromValue(value)
                            .orElseThrow(() ->
                                    new IllegalStateException("Unknown permission " + value)));
        }

        return permissions;
    }
}
