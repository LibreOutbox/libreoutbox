// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.security;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * The permission catalog. Roles grant permissions; API keys carry a subset as scopes. Permissions
 * marked {@code humanOnly} can never be granted to an API key.
 */
public enum Permission {
    WORKSPACE_READ("workspace:read", false),
    WORKSPACE_MANAGE("workspace:manage", true),
    WORKSPACE_DELETE("workspace:delete", true),
    MEMBERS_MANAGE("members:manage", true),
    API_KEYS_MANAGE("api-keys:manage", true),
    AUDIT_READ("audit:read", false),
    SYSTEM_READ("system:read", true),
    PROVIDERS_READ("providers:read", false),
    PROVIDERS_MANAGE("providers:manage", false),
    WEBHOOKS_READ("webhooks:read", false),
    WEBHOOKS_MANAGE("webhooks:manage", false),
    CONTACTS_READ("contacts:read", false),
    CONTACTS_WRITE("contacts:write", false),
    TEMPLATES_READ("templates:read", false),
    TEMPLATES_WRITE("templates:write", false),
    TEMPLATES_PUBLISH("templates:publish", false),
    SEQUENCES_READ("sequences:read", false),
    SEQUENCES_WRITE("sequences:write", false),
    SEQUENCES_PUBLISH("sequences:publish", false),
    AUDIENCES_READ("audiences:read", false),
    AUDIENCES_WRITE("audiences:write", false),
    CAMPAIGNS_READ("campaigns:read", false),
    CAMPAIGNS_WRITE("campaigns:write", false),
    CAMPAIGNS_LAUNCH("campaigns:launch", false),
    MESSAGES_READ("messages:read", false),
    MESSAGES_SEND("messages:send", false),
    EVENTS_READ("events:read", false),
    EVENTS_WRITE("events:write", false),
    STATS_READ("stats:read", false);

    private final String value;
    private final boolean humanOnly;

    Permission(String value, boolean humanOnly) {
        this.value = value;
        this.humanOnly = humanOnly;
    }

    public String value() {
        return value;
    }

    public boolean humanOnly() {
        return humanOnly;
    }

    /** Permissions that may be delegated to API keys and OAuth clients (not human-only). */
    public static Set<Permission> delegable() {
        Set<Permission> delegable = EnumSet.noneOf(Permission.class);
        Arrays.stream(values()).filter(p -> !p.humanOnly).forEach(delegable::add);

        return delegable;
    }

    public static Optional<Permission> fromValue(String value) {
        return Arrays.stream(values()).filter(p -> p.value.equals(value)).findFirst();
    }
}
