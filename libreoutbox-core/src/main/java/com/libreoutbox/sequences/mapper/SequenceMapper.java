// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.mapper;

import com.libreoutbox.sequences.api.dto.DefinitionProblemResponse;
import com.libreoutbox.sequences.api.dto.RunResponse;
import com.libreoutbox.sequences.api.dto.RunStepResponse;
import com.libreoutbox.sequences.api.dto.RunSummaryResponse;
import com.libreoutbox.sequences.api.dto.SequenceResponse;
import com.libreoutbox.sequences.api.dto.SequenceVersionResponse;
import com.libreoutbox.sequences.entity.Sequence;
import com.libreoutbox.sequences.entity.SequenceRun;
import com.libreoutbox.sequences.entity.SequenceRunStep;
import com.libreoutbox.sequences.entity.SequenceVersion;
import com.libreoutbox.sequences.model.DefinitionProblem;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Maps sequences, versions and runs to responses. */
public final class SequenceMapper {
    private SequenceMapper() {}

    public static SequenceResponse toResponse(Sequence sequence) {
        return new SequenceResponse(
                sequence.getId(),
                sequence.getKey(),
                sequence.getName(),
                sequence.getDescription(),
                sequence.getStatus(),
                sequence.getDraft(),
                sequence.getPublishedVersionNumber(),
                sequence.hasUnpublishedChanges(),
                sequence.getNextScheduledAt(),
                sequence.getCreatedAt(),
                sequence.getUpdatedAt());
    }

    public static SequenceVersionResponse toResponse(SequenceVersion version) {
        return new SequenceVersionResponse(
                version.getId(),
                version.getVersionNumber(),
                version.getDefinition(),
                version.getPublishedBy(),
                version.getCreatedAt());
    }

    public static RunSummaryResponse toSummary(
            SequenceRun run, int version, @Nullable String contactEmail) {
        return new RunSummaryResponse(
                run.getId(),
                run.getSequenceId(),
                version,
                run.getContactId(),
                contactEmail,
                run.getStatus(),
                run.getCurrentStep(),
                run.getWakeAt(),
                run.getStartedAt(),
                run.getEndedAt(),
                run.getExitReason());
    }

    public static RunResponse toResponse(
            SequenceRun run, int version, List<SequenceRunStep> steps) {
        return new RunResponse(
                run.getId(),
                run.getSequenceId(),
                version,
                run.getContactId(),
                run.getStatus(),
                run.getCurrentStep(),
                run.getWakeAt(),
                run.getWaitingEvent(),
                run.getStartedAt(),
                run.getEndedAt(),
                run.getExpiresAt(),
                run.getExitReason(),
                steps.stream().map(SequenceMapper::toResponse).toList());
    }

    public static RunStepResponse toResponse(SequenceRunStep step) {
        return new RunStepResponse(
                step.getStepKey(),
                step.getStepType(),
                step.getOutcome(),
                step.getDetail(),
                step.getOccurredAt());
    }

    public static List<DefinitionProblemResponse> toResponses(List<DefinitionProblem> problems) {
        return problems.stream()
                .map(problem -> new DefinitionProblemResponse(problem.path(), problem.message()))
                .toList();
    }
}
