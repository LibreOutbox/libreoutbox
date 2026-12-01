// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.api.CursorRequest;
import com.libreoutbox.common.api.KeysetCursor;
import com.libreoutbox.common.api.Pagination;
import com.libreoutbox.common.api.dto.PageMetadata;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.PaginationProperties;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.messaging.api.dto.ActivityItemResponse;
import com.libreoutbox.messaging.model.ActivityItem;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

/**
 * A contact's activity timeline merged from every {@link ContactActivitySource}, newest first by
 * {@code (occurredAt, id)}. Cursor paging: each source returns at most {@code size + 1} entries
 * older than the cursor, the merge keeps the newest {@code size}, and the last one becomes the next
 * cursor, so every page costs the same however deep the client pages and nothing is counted.
 */
@Service
@RequiredArgsConstructor
public class ContactActivityService {
    /** Depth of the offset paging still offered to MCP tools. */
    static final int MAX_DEPTH = 2000;

    /**
     * Newest first. Ties on the timestamp are broken by the id compared as unsigned bytes, the
     * order PostgreSQL and H2 use for UUID columns, so the merge agrees with each source's cursor.
     */
    static final Comparator<ActivityItem> NEWEST_FIRST =
            Comparator.comparing(ActivityItem::occurredAt)
                    .thenComparing(ActivityItem::id, ContactActivityService::compareUnsigned)
                    .reversed();

    private final ContactService contacts;
    private final List<ContactActivitySource> sources;
    private final PaginationProperties pagination;

    /**
     * A cursor page of the contact's timeline.
     *
     * @throws ApiException {@code NOT_FOUND} for an unknown contact, {@code VALIDATION_FAILED} for
     *     a malformed cursor
     */
    public PageResponse<ActivityItemResponse> activity(
            UUID workspaceId, UUID contactId, CursorRequest paging) {
        requireContact(workspaceId, contactId);
        int limit = paging.limit(pagination);
        KeysetCursor before = paging.after().orElse(null);
        List<ActivityItem> merged = merge(workspaceId, contactId, before, limit + 1);
        boolean hasNext = merged.size() > limit;
        List<ActivityItem> page = hasNext ? merged.subList(0, limit) : merged;
        String nextCursor = null;

        if (hasNext) {
            ActivityItem last = page.getLast();
            nextCursor = new KeysetCursor(last.occurredAt(), last.id()).encode();
        }

        return PageResponse.keyset(
                page.stream().map(ContactActivityService::toResponse).toList(), limit, nextCursor);
    }

    /**
     * An uncounted offset page of the timeline (used by MCP tools), limited to the newest {@value
     * #MAX_DEPTH} entries.
     *
     * @throws ApiException {@code NOT_FOUND} for an unknown contact, {@code VALIDATION_FAILED} for
     *     a page beyond the paging depth
     */
    public PageResponse<ActivityItemResponse> activity(
            UUID workspaceId, UUID contactId, Integer page, Integer size) {
        requireContact(workspaceId, contactId);
        Pageable pageable = Pagination.of(page, size, Sort.unsorted());
        long depth = pageable.getOffset() + pageable.getPageSize();

        if (depth > MAX_DEPTH) {
            throw ApiException.invalidField(
                    "page", "RANGE", "the activity can be paged up to " + MAX_DEPTH + " entries");
        }

        List<ActivityItem> merged = merge(workspaceId, contactId, null, (int) depth + 1);
        List<ActivityItemResponse> items =
                merged.stream()
                        .skip(pageable.getOffset())
                        .limit(pageable.getPageSize())
                        .map(ContactActivityService::toResponse)
                        .toList();

        return new PageResponse<>(
                items,
                new PageMetadata(
                        pageable.getPageNumber(),
                        pageable.getPageSize(),
                        null,
                        merged.size() > depth,
                        null));
    }

    private List<ActivityItem> merge(
            UUID workspaceId, UUID contactId, @Nullable KeysetCursor before, int limit) {
        return sources.stream()
                .flatMap(source -> source.recent(workspaceId, contactId, before, limit).stream())
                .sorted(NEWEST_FIRST)
                .limit(limit)
                .toList();
    }

    private void requireContact(UUID workspaceId, UUID contactId) {
        if (contacts.find(workspaceId, contactId).isEmpty()) {
            throw ApiException.notFound("Contact");
        }
    }

    private static int compareUnsigned(UUID first, UUID second) {
        int high =
                Long.compareUnsigned(
                        first.getMostSignificantBits(), second.getMostSignificantBits());

        return high != 0
                ? high
                : Long.compareUnsigned(
                        first.getLeastSignificantBits(), second.getLeastSignificantBits());
    }

    private static ActivityItemResponse toResponse(ActivityItem item) {
        return new ActivityItemResponse(
                item.type(),
                item.id(),
                item.occurredAt(),
                item.title(),
                item.details(),
                item.message() == null ? null : item.message().messageId(),
                item.message() == null ? null : item.message().templateKey(),
                item.message() == null ? null : item.message().subject());
    }
}
