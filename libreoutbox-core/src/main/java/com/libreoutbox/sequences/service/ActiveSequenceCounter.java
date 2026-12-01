// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.service;

import com.libreoutbox.messaging.service.ActiveSequenceCount;
import com.libreoutbox.sequences.model.SequenceStatus;
import com.libreoutbox.sequences.repository.SequenceRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** The number of {@code ACTIVE} sequences for the stats overview. */
@Component
@RequiredArgsConstructor
public class ActiveSequenceCounter implements ActiveSequenceCount {
    private final SequenceRepository sequences;

    @Override
    @Transactional(readOnly = true)
    public long activeSequences(UUID workspaceId) {
        return sequences.countByWorkspaceIdAndStatus(workspaceId, SequenceStatus.ACTIVE);
    }
}
