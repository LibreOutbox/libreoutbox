// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.awsses;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Explains an SES access denial by the kind of resource IAM refused, so an administrator can fix
 * the policy. The AWS message names the denied action and resource ARN; only their kind is kept,
 * never the ARN or the addresses in it.
 */
final class AwsSesAccessDenied {
    static final String DEFAULT = "Check the AWS credentials and IAM permissions.";

    private static final Pattern ACTION = Pattern.compile("perform\\W+(ses:[A-Za-z]+)");
    private static final Pattern RESOURCE =
            Pattern.compile(
                    "on resource\\W+arn:aws[a-z-]*:ses:[^:]*:[0-9]*:([a-z-]+)/([^`'\"\\s]+)");

    private AwsSesAccessDenied() {}

    static String explain(String awsMessage, String fromEmail) {
        if (awsMessage == null) {
            return DEFAULT;
        }

        Matcher action = ACTION.matcher(awsMessage);

        if (action.find() && "ses:ApplyTrackingConfigurationOverrides".equals(action.group(1))) {
            return "Allow ses:ApplyTrackingConfigurationOverrides on \"*\" in the IAM policy.";
        }

        Matcher resource = RESOURCE.matcher(awsMessage);

        if (!resource.find()) {
            return DEFAULT;
        }

        return switch (resource.group(1)) {
            case "configuration-set" ->
                    "The IAM policy does not allow ses:SendEmail on the configuration set.";
            case "identity" ->
                    isSender(resource.group(2), fromEmail)
                            ? "The IAM policy does not allow ses:SendEmail on the sender identity."
                            : "The IAM policy does not allow ses:SendEmail on another identity,"
                                    + " likely the recipient while the account is in the SES"
                                    + " sandbox.";
            default -> DEFAULT;
        };
    }

    private static boolean isSender(String identity, String fromEmail) {
        String name = identity.toLowerCase(Locale.ROOT);
        String sender = fromEmail.toLowerCase(Locale.ROOT);

        return name.equals(sender) || name.equals(sender.substring(sender.indexOf('@') + 1));
    }
}
