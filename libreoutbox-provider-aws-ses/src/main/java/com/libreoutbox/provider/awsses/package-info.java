// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

/**
 * Amazon SES delivery and Amazon SNS feedback. RSA is restricted to verifying AWS signature version
 * 2. When SNS offers a post-quantum signature, add its verifier by version, migrate topics and
 * retire version 2 after outstanding deliveries drain. No signing keys are stored here.
 */
package com.libreoutbox.provider.awsses;
