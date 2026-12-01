// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Entry point of the self-hosted LibreOutbox server. All behaviour comes from libreoutbox-core. */
@SpringBootApplication
public class LibreOutboxApplication {
    public static void main(String[] args) {
        SpringApplication.run(LibreOutboxApplication.class, args);
    }
}
