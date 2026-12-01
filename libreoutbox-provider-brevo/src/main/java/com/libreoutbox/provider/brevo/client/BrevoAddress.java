// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.brevo.client;

import com.fasterxml.jackson.annotation.JsonInclude;

/** A sender, recipient or reply-to address of the Brevo API. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record BrevoAddress(String email, String name) {
    @Override
    public String toString() {
        return "BrevoAddress[hidden]";
    }
}
