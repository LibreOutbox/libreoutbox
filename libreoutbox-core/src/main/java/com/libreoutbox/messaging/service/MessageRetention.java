// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.messaging.config.MessagingProperties;
import com.libreoutbox.messaging.model.MessageStatus;
import com.libreoutbox.messaging.repository.MessageRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Clears the rendered content (HTML and text bodies, tracked links) of final messages older than
 * {@code libreoutbox.delivery.content-retention}, in batches. Subjects, statuses, attempts and
 * events are kept, so statistics never change. Click redirects of cleared messages stop working.
 */
@Slf4j
@Component
public class MessageRetention {
    private static final Set<MessageStatus> FINAL =
            EnumSet.of(
                    MessageStatus.SENT,
                    MessageStatus.FAILED,
                    MessageStatus.SUPPRESSED,
                    MessageStatus.CANCELLED);

    private final MessageRepository messages;
    private final Clock clock;
    private final TransactionTemplate transaction;
    private final Duration retention;
    private final int batchSize;

    public MessageRetention(
            MessageRepository messages,
            Clock clock,
            PlatformTransactionManager transactionManager,
            LibreOutboxProperties properties,
            MessagingProperties messaging) {
        this.messages = messages;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
        this.retention = properties.delivery().contentRetention();
        this.batchSize = messaging.retentionBatchSize();
    }

    /** Clears expired content of all messages; returns how many were cleared. */
    public int clearExpiredContent() {
        Instant cutoff = clock.instant().minus(retention);
        int total = 0;
        int cleared;

        do {
            cleared = transaction.execute(status -> clearBatch(cutoff));
            total += cleared;
        } while (cleared == batchSize);

        return total;
    }

    private int clearBatch(Instant cutoff) {
        List<UUID> ids = messages.findWithExpiredContent(cutoff, FINAL, Limit.of(batchSize));

        if (ids.isEmpty()) {
            return 0;
        }

        messages.clearContent(ids, FINAL);

        return ids.size();
    }
}
