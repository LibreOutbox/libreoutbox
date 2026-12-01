// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.repository;

import com.libreoutbox.sequences.entity.SequenceRunStep;
import com.libreoutbox.sequences.model.StepOutcomeCount;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Step history of runs; every query is scoped by workspace. */
public interface SequenceRunStepRepository extends JpaRepository<SequenceRunStep, UUID> {
    List<SequenceRunStep> findByWorkspaceIdAndRunIdOrderBySequenceNumberAsc(
            UUID workspaceId, UUID runId);

    @Query(
            "select new com.libreoutbox.sequences.model.StepOutcomeCount(s.stepKey, s.stepType,"
                    + " s.outcome, count(s)) from SequenceRunStep s"
                    + " where s.workspaceId = :workspaceId and s.sequenceId = :sequenceId"
                    + " group by s.stepKey, s.stepType, s.outcome")
    List<StepOutcomeCount> countByStepAndOutcome(UUID workspaceId, UUID sequenceId);
}
