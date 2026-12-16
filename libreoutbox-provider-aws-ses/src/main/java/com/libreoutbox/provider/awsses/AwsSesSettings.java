// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.awsses;

import com.libreoutbox.provider.api.ProviderDescriptor;
import com.libreoutbox.provider.api.SettingField;
import com.libreoutbox.provider.api.SettingType;
import com.libreoutbox.provider.api.SettingViolation;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sesv2.SesV2Client;

final class AwsSesSettings {
    static final String REGION = "region";
    static final String KEY = "accessKeyId";
    static final String SECRET = "secretAccessKey";
    static final String SET = "configurationSet";
    static final String TOPIC = "topicArn";
    static final List<String> REGIONS =
            SesV2Client.serviceMetadata().regions().stream()
                    .map(Region::id)
                    .filter(id ->
                            id.matches("(af|ap|ca|eu|il|me|mx|sa|us)-[a-z]+-[0-9]+")
                                    && !id.startsWith("us-gov-"))
                    .sorted()
                    .toList();

    static final ProviderDescriptor DESCRIPTOR =
            new ProviderDescriptor(
                    "AWS_SES",
                    "Amazon SES",
                    List.of(
                            SettingField.builder(REGION, "AWS region", SettingType.ENUM)
                                    .required()
                                    .allowedValues(REGIONS)
                                    .build(),
                            SettingField.builder(KEY, "Access key ID", SettingType.STRING)
                                    .required()
                                    .secret()
                                    .maxLength(128)
                                    .build(),
                            SettingField.builder(SECRET, "Secret access key", SettingType.STRING)
                                    .required()
                                    .secret()
                                    .maxLength(128)
                                    .build(),
                            SettingField.builder(SET, "Configuration set", SettingType.STRING)
                                    .required()
                                    .maxLength(64)
                                    .description(
                                            "The SES configuration set publishing events to SNS.")
                                    .build(),
                            SettingField.builder(TOPIC, "SNS topic ARN", SettingType.STRING)
                                    .required()
                                    .maxLength(320)
                                    .description(
                                            "A dedicated Standard topic in the same AWS region with signature version 2.")
                                    .build()),
                    100,
                    true,
                    true,
                    false,
                    true,
                    AwsSesSettings::validate);

    private AwsSesSettings() {}

    private static List<SettingViolation> validate(Map<String, Object> settings) {
        List<SettingViolation> errors = new ArrayList<>();

        if (!settings.get(SET).toString().matches("[a-zA-Z0-9_-]+")) {
            errors.add(
                    new SettingViolation(
                            SET, "INVALID", "Use letters, digits, hyphens or underscores."));
        }

        if (!settings.get(TOPIC)
                .toString()
                .matches(
                        "arn:aws:sns:"
                                + settings.get(REGION)
                                + ":[0-9]{12}:[a-zA-Z0-9_-]{1,256}")) {
            errors.add(
                    new SettingViolation(
                            TOPIC,
                            "INVALID",
                            "Use a Standard SNS topic ARN in the selected region."));
        }

        return errors;
    }
}
