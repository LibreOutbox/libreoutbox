// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.libreoutbox.common.validation.TimeZoneId;
import com.libreoutbox.events.validation.EventNames;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * What starts runs of a sequence.
 *
 * @param type the trigger type
 * @param event {@code EVENT}: the event name
 * @param cron {@code SCHEDULE}: six fields {@code sec min hour day month weekday}
 * @param timezone {@code SCHEDULE}: the IANA time zone of the cron expression
 * @param audienceId {@code SCHEDULE}: the audience to enrol, or {@code null} for every eligible
 *     contact
 */
@Schema(description = "The trigger of a sequence")
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TriggerDefinition(
        @Schema(example = "EVENT") @NotNull TriggerType type,
        @Schema(example = "user.signed_up")
                @Pattern(regexp = EventNames.PATTERN, message = EventNames.MESSAGE)
                @Nullable String event,
        @Schema(example = "0 0 9 * * MON") @Size(max = 100) @Nullable String cron,
        @Schema(example = "Europe/Sofia") @TimeZoneId @Nullable String timezone,
        @Nullable UUID audienceId) {}
