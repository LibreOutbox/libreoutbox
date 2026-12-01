// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.links;

/**
 * The links LibreOutbox generates for a workspace, with the API field that configures each one and
 * the path of LibreOutbox's own endpoint below {@code libreoutbox.public-url} (the default).
 */
public enum EmailLink {
    /** The {@code List-Unsubscribe} header URL mail clients POST to (RFC 8058). */
    ONE_CLICK_UNSUBSCRIBE("oneClickUnsubscribeUrl", "/api/u/" + LinkTemplate.TOKEN, false),

    /** The unsubscribe link people open from the email body ({@code {{unsubscribeUrl}}}). */
    UNSUBSCRIBE("unsubscribeUrl", "/api/u/" + LinkTemplate.TOKEN, false),

    /** The open tracking pixel. */
    OPEN_TRACKING("openTrackingUrl", "/api/t/o/" + LinkTemplate.TOKEN, false),

    /** The click redirect of the tracked link with the given index. */
    CLICK_TRACKING(
            "clickTrackingUrl", "/api/t/c/" + LinkTemplate.TOKEN + "/" + LinkTemplate.INDEX, true),

    /** The delivery feedback webhook of providers that report by webhook. */
    PROVIDER_FEEDBACK(
            "providerFeedbackUrl", "/api/v1/provider-feedback/" + LinkTemplate.TOKEN, false);

    private final String field;
    private final String defaultPath;
    private final boolean indexed;

    EmailLink(String field, String defaultPath, boolean indexed) {
        this.field = field;
        this.defaultPath = defaultPath;
        this.indexed = indexed;
    }

    /** The name of the API field that holds the template. */
    public String field() {
        return field;
    }

    /** The path of LibreOutbox's own endpoint, with placeholders. */
    public String defaultPath() {
        return defaultPath;
    }

    /** Whether the template needs {@code {index}} besides {@code {token}}. */
    public boolean indexed() {
        return indexed;
    }
}
