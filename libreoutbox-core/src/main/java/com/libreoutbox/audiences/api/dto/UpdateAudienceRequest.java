// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.api.dto;

import com.libreoutbox.common.validation.BoundedJson;
import com.libreoutbox.common.validation.ResourceKey;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Map;

/** Partial update of an audience; null fields are left unchanged. */
@Schema(description = "Partial update of an audience")
public record UpdateAudienceRequest(
        @ResourceKey String key,
        @Size(min = 1, max = 100) @Pattern(regexp = ".*\\S.*", message = "must not be blank")
                String name,
        @Schema(description = "New description; an empty string removes it") @Size(max = 1000)
                String description,
        @Schema(description = "New predicate over contact.*") @BoundedJson
                Map<String, Object> definition,
        @Schema(description = "Archive (true) or restore (false) the audience") Boolean archived) {}
