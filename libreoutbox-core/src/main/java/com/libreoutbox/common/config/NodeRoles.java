// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.config;

import java.util.EnumSet;
import java.util.Set;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;

/**
 * Reads {@code libreoutbox.roles} where the typed {@link LibreOutboxProperties} are not available
 * yet (bean conditions). Both use the same default: every role.
 */
public final class NodeRoles {
    public static final String PROPERTY = "libreoutbox.roles";

    private NodeRoles() {}

    public static Set<NodeRole> of(Environment environment) {
        Set<NodeRole> roles =
                Binder.get(environment)
                        .bind(PROPERTY, Bindable.setOf(NodeRole.class))
                        .orElseGet(() -> EnumSet.allOf(NodeRole.class));

        return roles.isEmpty() ? EnumSet.allOf(NodeRole.class) : EnumSet.copyOf(roles);
    }
}
