// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.model;

import com.libreoutbox.common.security.Permission;
import com.libreoutbox.common.security.Role;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * OAuth scopes are LibreOutbox permissions (for example {@code contacts:read}), so a token can
 * never do more than the same permission allows in the REST API. Human-only permissions (members,
 * API keys, workspace settings) are never scopes. Unknown requested scopes (such as {@code
 * offline_access} or {@code openid}) are ignored, as RFC 6749 section 3.3 allows.
 */
public final class OAuthScopes {
    /** Every permission that may be granted to an OAuth client, in catalog order. */
    public static final Set<Permission> SUPPORTED =
            Collections.unmodifiableSet(Permission.delegable());

    private OAuthScopes() {}

    /** Scope values of {@link #SUPPORTED}, for discovery metadata. */
    public static List<String> supportedValues() {
        return SUPPORTED.stream().map(Permission::value).toList();
    }

    /**
     * The supported scopes named in a space-separated scope parameter; unknown values are dropped.
     */
    public static Set<Permission> parse(String scope) {
        Set<Permission> parsed = EnumSet.noneOf(Permission.class);

        if (scope == null || scope.isBlank()) {
            return parsed;
        }

        for (String value : scope.trim().split("\\s+", -1)) {
            Permission.fromValue(value).filter(SUPPORTED::contains).ifPresent(parsed::add);
        }

        return parsed;
    }

    /** Parses values, failing for values that are not supported scopes. */
    public static Optional<Set<Permission>> parseStrict(List<String> values) {
        Set<Permission> parsed = EnumSet.noneOf(Permission.class);

        for (String value : values) {
            Optional<Permission> permission =
                    Permission.fromValue(value).filter(SUPPORTED::contains);

            if (permission.isEmpty()) {
                return Optional.empty();
            }

            parsed.add(permission.get());
        }

        return Optional.of(parsed);
    }

    /** The space-separated, sorted representation stored and returned in token responses. */
    public static String format(Set<Permission> scopes) {
        return scopes.stream().map(Permission::value).sorted().collect(Collectors.joining(" "));
    }

    /** Scopes a member with {@code role} may grant out of {@code requested}. */
    public static Set<Permission> grantable(Role role, Set<Permission> requested) {
        Set<Permission> grantable = EnumSet.noneOf(Permission.class);

        for (Permission permission : requested) {
            if (role.permissions().contains(permission) && SUPPORTED.contains(permission)) {
                grantable.add(permission);
            }
        }

        return grantable;
    }

    /** The area of a scope: the part before the colon, such as {@code contacts}. */
    public static String area(Permission permission) {
        return permission.value().split(":", 2)[0];
    }

    /** The display name of a scope area on the consent screen. */
    public static String areaLabel(String area) {
        return switch (area) {
            case "workspace" -> "Workspace";
            case "audit" -> "Audit log";
            case "providers" -> "Email providers";
            case "webhooks" -> "Webhooks";
            case "contacts" -> "Contacts and suppressions";
            case "templates" -> "Templates, layouts and partials";
            case "sequences" -> "Sequences";
            case "audiences" -> "Audiences";
            case "campaigns" -> "Campaigns";
            case "messages" -> "Emails";
            case "events" -> "Events";
            case "stats" -> "Statistics";
            default -> area.substring(0, 1).toUpperCase(Locale.ROOT) + area.substring(1);
        };
    }

    /** A short human-readable description of a scope for the consent screen. */
    public static String describe(Permission permission) {
        String[] parts = permission.value().split(":", 2);
        String resource = parts[0].replace('-', ' ');

        return switch (parts[1]) {
            case "read" -> "audit".equals(resource) ? "View the audit log" : "View " + resource;
            case "write" -> "Create, change and delete " + resource;
            case "publish" -> "Publish " + resource;
            case "launch" -> "Launch, pause and cancel " + resource;
            case "send" -> "Send " + resource;
            case "manage" -> "Manage " + resource;
            default -> permission.value();
        };
    }
}
