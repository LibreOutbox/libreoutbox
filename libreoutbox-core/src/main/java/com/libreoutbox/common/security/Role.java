// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.security;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/** Workspace roles and the permissions each one grants. */
public enum Role {
    OWNER(EnumSet.allOf(Permission.class)),
    ADMIN(
            EnumSet.complementOf(
                    EnumSet.of(Permission.WORKSPACE_MANAGE, Permission.WORKSPACE_DELETE))),
    EDITOR(
            EnumSet.of(
                    Permission.WORKSPACE_READ,
                    Permission.PROVIDERS_READ,
                    Permission.CONTACTS_READ,
                    Permission.CONTACTS_WRITE,
                    Permission.TEMPLATES_READ,
                    Permission.TEMPLATES_WRITE,
                    Permission.TEMPLATES_PUBLISH,
                    Permission.SEQUENCES_READ,
                    Permission.SEQUENCES_WRITE,
                    Permission.SEQUENCES_PUBLISH,
                    Permission.AUDIENCES_READ,
                    Permission.AUDIENCES_WRITE,
                    Permission.CAMPAIGNS_READ,
                    Permission.CAMPAIGNS_WRITE,
                    Permission.CAMPAIGNS_LAUNCH,
                    Permission.MESSAGES_READ,
                    Permission.MESSAGES_SEND,
                    Permission.EVENTS_READ,
                    Permission.EVENTS_WRITE,
                    Permission.STATS_READ)),
    VIEWER(
            EnumSet.of(
                    Permission.WORKSPACE_READ,
                    Permission.PROVIDERS_READ,
                    Permission.CONTACTS_READ,
                    Permission.TEMPLATES_READ,
                    Permission.SEQUENCES_READ,
                    Permission.AUDIENCES_READ,
                    Permission.CAMPAIGNS_READ,
                    Permission.MESSAGES_READ,
                    Permission.EVENTS_READ,
                    Permission.STATS_READ));

    // Wrapped with Collections.unmodifiableSet in the constructor, so the field is effectively
    // immutable.
    @SuppressWarnings("ImmutableEnumChecker")
    private final Set<Permission> permissions;

    Role(Set<Permission> permissions) {
        this.permissions = Collections.unmodifiableSet(permissions);
    }

    public Set<Permission> permissions() {
        return permissions;
    }

    /** Whether a member with this role may assign the target role to someone else. */
    public boolean canAssign(Role target) {
        return this == OWNER || (this == ADMIN && target != OWNER);
    }
}
