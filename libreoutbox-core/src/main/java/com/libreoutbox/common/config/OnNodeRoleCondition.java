// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.config;

import java.util.Map;
import java.util.Set;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;

/** Matches when {@code libreoutbox.roles} contains the role of {@link ConditionalOnNodeRole}. */
class OnNodeRoleCondition implements Condition {
    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        Map<String, Object> attributes =
                metadata.getAnnotationAttributes(ConditionalOnNodeRole.class.getName());

        if (attributes == null) {
            return true;
        }

        Set<NodeRole> roles = NodeRoles.of(context.getEnvironment());

        return roles.contains((NodeRole) attributes.get("value"));
    }
}
