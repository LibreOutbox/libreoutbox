// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.service;

import com.libreoutbox.common.crypto.SecureTokens;
import com.libreoutbox.workspaces.repository.WorkspaceRepository;
import java.text.Normalizer;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Derives unique, URL-safe workspace slugs from names. */
@Component
@RequiredArgsConstructor
public class SlugGenerator {
    private static final int MAX_BASE_LENGTH = 100;

    private final WorkspaceRepository workspaces;

    public String unique(String name) {
        String base = base(name);

        if (!workspaces.existsBySlug(base)) {
            return base;
        }

        String candidate;

        do {
            candidate =
                    base
                            + "-"
                            + SecureTokens.urlSafe(4)
                                    .toLowerCase(Locale.ROOT)
                                    .replaceAll("[^a-z0-9]", "x");
        } while (workspaces.existsBySlug(candidate));

        return candidate;
    }

    static String base(String name) {
        String ascii =
                Normalizer.normalize(name == null ? "" : name, Normalizer.Form.NFKD)
                        .replaceAll("\\p{M}", "")
                        .toLowerCase(Locale.ROOT)
                        .replaceAll("[^a-z0-9]+", "-")
                        .replaceAll("(^-+)|(-+$)", "");

        if (ascii.isEmpty()) {
            return "workspace";
        }

        return ascii.length() > MAX_BASE_LENGTH
                ? ascii.substring(0, MAX_BASE_LENGTH).replaceAll("-+$", "")
                : ascii;
    }
}
