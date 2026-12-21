// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.libreoutbox.common.validation.IsoDuration;
import com.libreoutbox.common.validation.ResourceKey;
import com.libreoutbox.contacts.validation.ContactAttributes;
import com.libreoutbox.events.validation.EventNames;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * One step of a sequence. A single shape covers every step type; which fields a type requires and
 * allows is checked by the definition validator.
 *
 * <ul>
 *   <li>{@code SEND_EMAIL}: {@code template}, branches {@code next}, {@code failed}, {@code
 *       suppressed}
 *   <li>{@code DELAY}: {@code duration}, branch {@code next}
 *   <li>{@code WAIT_FOR_EVENT}: {@code event}, {@code timeout}, branches {@code received}, {@code
 *       timedOut}; which events a wait can use is described by {@link #EVENT_DESCRIPTION}
 *   <li>{@code CONDITION}: {@code condition} (a predicate), branches {@code yes}, {@code no}
 *   <li>{@code WEBHOOK}: {@code webhook} (endpoint key), {@code method} (POST, PUT or PATCH;
 *       default POST), branches {@code next}, {@code failed}
 *   <li>{@code UPDATE_CONTACT}: {@code attributes} and/or {@code subscribed}, branch {@code next}
 *   <li>{@code EXIT}: optional {@code reason}
 * </ul>
 *
 * A missing branch ends the run.
 */
@Schema(description = "A sequence step; the fields depend on the type")
@JsonInclude(JsonInclude.Include.NON_NULL)
public record StepDefinition(
        @Schema(example = "SEND_EMAIL") @NotNull StepType type,
        @Schema(example = "welcome") @ResourceKey @Nullable String template,
        @Nullable String next,
        @Nullable String failed,
        @Nullable String suppressed,
        @Schema(example = "P2D") @IsoDuration @Nullable String duration,
        @Schema(description = StepDefinition.EVENT_DESCRIPTION, example = "plan.upgraded")
                @Pattern(regexp = EventNames.PATTERN, message = EventNames.MESSAGE)
                @Nullable String event,
        @Schema(example = "P7D") @IsoDuration @Nullable String timeout,
        @Nullable String received,
        @Nullable String timedOut,
        @Schema(description = "A predicate over contact.*, event.* and run.*")
                @Nullable Map<String, Object> condition,
        @Nullable String yes,
        @Nullable String no,
        @Schema(example = "crm") @ResourceKey @Nullable String webhook,
        @Schema(example = "POST") @Nullable String method,
        @ContactAttributes @Nullable Map<String, Object> attributes,
        @Nullable Boolean subscribed,
        @Size(max = 200) @Nullable String reason) {

    /** The API description of {@code event}: which events a {@code WAIT_FOR_EVENT} step uses. */
    public static final String EVENT_DESCRIPTION =
            "WAIT_FOR_EVENT: the event name to wait for (matching the run's correlation key when"
                    + " the run has one). The wait continues with received on an event arriving"
                    + " while it waits, or on the oldest matching event the run has not used yet"
                    + " that was stored since the step before the wait began and before the"
                    + " timeout: since the start of the previous step that is not a wait, since"
                    + " the previous wait resolved, or, for a wait right after the trigger, since"
                    + " the trigger event was stored (the run's start for manual and scheduled"
                    + " runs). So a wait after a SEND_EMAIL step only sees events stored since"
                    + " that step started; the trigger event and events used by earlier waits"
                    + " never count again.";

    public StepDefinition {
        condition = copy(condition);
        attributes = copy(attributes);
    }

    /** The fields that are set, by JSON name, except {@code type}. */
    public Map<String, Object> presentFields() {
        Map<String, Object> fields = new LinkedHashMap<>();
        put(fields, "template", template);
        put(fields, "next", next);
        put(fields, "failed", failed);
        put(fields, "suppressed", suppressed);
        put(fields, "duration", duration);
        put(fields, "event", event);
        put(fields, "timeout", timeout);
        put(fields, "received", received);
        put(fields, "timedOut", timedOut);
        put(fields, "condition", condition);
        put(fields, "yes", yes);
        put(fields, "no", no);
        put(fields, "webhook", webhook);
        put(fields, "method", method);
        put(fields, "attributes", attributes);
        put(fields, "subscribed", subscribed);
        put(fields, "reason", reason);

        return fields;
    }

    /** The branch fields that are set, by JSON name, with their target step keys. */
    public Map<String, String> branches() {
        Map<String, String> branches = new LinkedHashMap<>();
        put(branches, "next", next);
        put(branches, "failed", failed);
        put(branches, "suppressed", suppressed);
        put(branches, "received", received);
        put(branches, "timedOut", timedOut);
        put(branches, "yes", yes);
        put(branches, "no", no);

        return branches;
    }

    private static <T> void put(Map<String, T> fields, String name, T value) {
        if (value != null) {
            fields.put(name, value);
        }
    }

    private static Map<String, Object> copy(Map<String, Object> values) {
        return values == null ? null : Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }
}
