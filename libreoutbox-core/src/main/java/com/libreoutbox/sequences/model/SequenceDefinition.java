// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.libreoutbox.common.validation.IsoDuration;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * A sequence definition: the trigger, the reentry policy, an optional maximum run lifetime and the
 * step graph starting at {@code start}. {@code layout} holds builder node positions and is ignored
 * by the engine. A missing {@code reentry} means {@link Reentry#ONCE}.
 */
@Schema(description = "A sequence definition")
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SequenceDefinition(
        @NotNull @Valid TriggerDefinition trigger,
        @Schema(example = "welcome") @NotBlank String start,
        @Schema(example = "ONCE") Reentry reentry,
        @Schema(example = "P30D", description = "Runs taking longer end as EXPIRED") @IsoDuration
                @Nullable String maxLifetime,
        @NotEmpty @Size(max = SequenceDefinition.MAX_STEPS)
                Map<String, @NotNull @Valid StepDefinition> steps,
        @Schema(description = "Builder node positions; ignored by the engine")
                @Nullable Map<String, Object> layout) {
    public static final int MAX_STEPS = 100;

    public SequenceDefinition {
        reentry = reentry == null ? Reentry.ONCE : reentry;
        steps = steps == null ? null : Collections.unmodifiableMap(new LinkedHashMap<>(steps));
        layout = layout == null ? null : Collections.unmodifiableMap(new LinkedHashMap<>(layout));
    }

    /** The step with the key, or {@code null}. */
    public StepDefinition step(String key) {
        if (steps == null || key == null) {
            return null;
        }

        return steps.get(key);
    }
}
