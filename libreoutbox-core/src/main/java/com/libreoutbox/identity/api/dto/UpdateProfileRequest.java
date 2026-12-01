// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Updates the signed-in user's profile. */
public record UpdateProfileRequest(@NotBlank @Size(max = 100) String displayName) {}
