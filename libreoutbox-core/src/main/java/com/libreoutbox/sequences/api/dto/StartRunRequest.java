// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.api.dto;

import com.libreoutbox.common.validation.BoundedJson;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.Map;

/** Starts a run of a sequence with a MANUAL trigger for an existing contact. */
@Schema(description = "A manual run")
public record StartRunRequest(
        @NotNull @Valid RunContactRequest contact,
        @Schema(description = "The run data, available as run.data.* and {{data.*}}") @BoundedJson
                Map<String, Object> data) {}
