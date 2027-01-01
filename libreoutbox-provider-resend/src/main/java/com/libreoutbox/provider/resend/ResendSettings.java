// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.resend;

import com.libreoutbox.provider.api.ProviderDescriptor;
import com.libreoutbox.provider.api.SettingField;
import com.libreoutbox.provider.api.SettingType;
import java.util.List;

/** The settings of a Resend connection. */
final class ResendSettings {
    static final String TYPE = "RESEND";
    static final String API_KEY = "apiKey";
    static final String SIGNING_SECRET = "webhookSigningSecret";
    static final String SENDING_MODE = "sendingMode";

    /** One request per email. */
    static final String SINGLE = "SINGLE";

    /** Up to {@link #MAX_BATCH_SIZE} emails per request. */
    static final String BATCH = "BATCH";

    /** Resend's limit of emails per batch request. */
    static final int MAX_BATCH_SIZE = 100;

    static final ProviderDescriptor DESCRIPTOR =
            new ProviderDescriptor(
                    TYPE,
                    "Resend",
                    List.of(
                            SettingField.builder(API_KEY, "API key", SettingType.STRING)
                                    .required()
                                    .secret()
                                    .maxLength(512)
                                    .description("A Resend API key. Sending access is enough.")
                                    .build(),
                            SettingField.builder(
                                            SIGNING_SECRET,
                                            "Webhook signing secret",
                                            SettingType.STRING)
                                    .secret()
                                    .maxLength(512)
                                    .description(
                                            "Shown by Resend after you add the webhook (whsec_...)."
                                                    + " Webhook calls are rejected until it is"
                                                    + " saved here.")
                                    .build(),
                            SettingField.builder(SENDING_MODE, "Sending mode", SettingType.ENUM)
                                    .allowedValues(List.of(SINGLE, BATCH))
                                    .defaultValue(SINGLE)
                                    .description(
                                            "SINGLE sends one request per email: Resend prevents"
                                                    + " duplicates for 24 hours, but its default"
                                                    + " limit allows about 10 emails per second."
                                                    + " BATCH sends up to 100 emails per request:"
                                                    + " much faster, but an email can rarely be"
                                                    + " sent twice when Resend's reply to a batch"
                                                    + " is lost.")
                                    .build()),
                    MAX_BATCH_SIZE,
                    true,
                    true,
                    false);

    private ResendSettings() {}
}
