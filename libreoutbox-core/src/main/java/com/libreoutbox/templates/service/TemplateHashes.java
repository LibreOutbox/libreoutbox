// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.service;

import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.common.json.Json;
import com.libreoutbox.templates.model.TemplateContent;
import java.util.Arrays;

/** Content hashes that detect whether a draft differs from a published revision. */
final class TemplateHashes {
    private TemplateHashes() {}

    /** SHA-256 of the JSON array of all content fields (unambiguous, unlike concatenation). */
    static String of(TemplateContent content) {
        return Hashes.sha256Hex(
                Json.write(
                        Arrays.asList(
                                content.category().name(),
                                content.subject(),
                                content.preheader(),
                                content.html(),
                                content.text())));
    }
}
