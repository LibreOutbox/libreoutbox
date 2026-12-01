// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.links;

import com.libreoutbox.common.config.LibreOutboxProperties;
import org.springframework.stereotype.Component;

/**
 * The default email links: LibreOutbox's own endpoints below {@code libreoutbox.public-url}, as
 * templates with placeholders. Used when a workspace sets no template of its own.
 */
@Component
public class EmailLinkDefaults {
    private final String base;

    public EmailLinkDefaults(LibreOutboxProperties properties) {
        this.base = properties.publicUrl().replaceAll("/+$", "");
    }

    /** The public URL without trailing slashes. */
    public String base() {
        return base;
    }

    /** The default template of a link, such as {@code https://api.example.com/api/u/{token}}. */
    public String template(EmailLink link) {
        return base + link.defaultPath();
    }
}
