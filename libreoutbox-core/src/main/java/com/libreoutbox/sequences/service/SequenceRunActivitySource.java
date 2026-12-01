// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.service;

import com.libreoutbox.common.api.KeysetCursor;
import com.libreoutbox.messaging.model.ActivityItem;
import com.libreoutbox.messaging.service.ContactActivitySource;
import com.libreoutbox.sequences.model.RunActivity;
import com.libreoutbox.sequences.repository.SequenceRunRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sequence runs of a contact for its activity timeline, dated by their start; the title is the
 * sequence key.
 */
@Component
@RequiredArgsConstructor
public class SequenceRunActivitySource implements ContactActivitySource {
    public static final String TYPE = "sequence_run";

    private final SequenceRunRepository runs;

    @Override
    @Transactional(readOnly = true)
    public List<ActivityItem> recent(
            UUID workspaceId, UUID contactId, @Nullable KeysetCursor before, int limit) {
        List<RunActivity> found =
                before == null
                        ? runs.recentOfContact(workspaceId, contactId, Limit.of(limit))
                        : runs.recentOfContactBefore(
                                workspaceId, contactId, before.at(), before.id(), Limit.of(limit));

        return found.stream().map(SequenceRunActivitySource::toItem).toList();
    }

    static ActivityItem toItem(RunActivity run) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("sequenceId", run.sequenceId());
        details.put("sequenceName", run.sequenceName());
        details.put("status", run.status().name());
        putIfPresent(details, "currentStep", run.currentStep());
        putIfPresent(details, "endedAt", run.endedAt());
        putIfPresent(details, "exitReason", run.exitReason());

        return new ActivityItem(TYPE, run.runId(), run.startedAt(), run.sequenceKey(), details);
    }

    private static void putIfPresent(Map<String, Object> details, String key, Object value) {
        if (value != null) {
            details.put(key, value);
        }
    }
}
