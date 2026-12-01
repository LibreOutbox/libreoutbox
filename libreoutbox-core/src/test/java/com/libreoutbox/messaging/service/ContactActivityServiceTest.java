// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import static com.libreoutbox.messaging.service.MessagingFixtures.CONTACT;
import static com.libreoutbox.messaging.service.MessagingFixtures.NOW;
import static com.libreoutbox.messaging.service.MessagingFixtures.WORKSPACE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.api.CursorRequest;
import com.libreoutbox.common.api.KeysetCursor;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.PaginationProperties;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.contacts.model.ContactStatus;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.messaging.api.dto.ActivityItemResponse;
import com.libreoutbox.messaging.model.ActivityItem;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ContactActivityServiceTest {
    private static final PaginationProperties PAGINATION = new PaginationProperties(20, 100);

    private final ContactService contacts = mock(ContactService.class);

    @Test
    void given_twoSources_when_activityWithCursor_then_mergedNewestFirstAcrossPages() {
        // GIVEN
        knownContact();
        ContactActivitySource messages = source(List.of(item("m", 30), item("m", 10)));
        ContactActivitySource events = source(List.of(item("e", 40), item("e", 20), item("e", 5)));
        ContactActivityService service =
                new ContactActivityService(contacts, List.of(messages, events), PAGINATION);

        // WHEN
        PageResponse<ActivityItemResponse> first =
                service.activity(WORKSPACE, CONTACT, CursorRequest.first(2));
        PageResponse<ActivityItemResponse> second =
                service.activity(
                        WORKSPACE, CONTACT, new CursorRequest(first.page().nextCursor(), 2));
        PageResponse<ActivityItemResponse> last =
                service.activity(
                        WORKSPACE, CONTACT, new CursorRequest(second.page().nextCursor(), 2));

        // THEN
        assertThat(first.items())
                .extracting(ActivityItemResponse::occurredAt)
                .containsExactly(NOW.plusSeconds(40), NOW.plusSeconds(30));
        assertThat(first.page().hasNext()).isTrue();
        assertThat(first.page().totalElements()).isNull();
        assertThat(second.items()).extracting(ActivityItemResponse::type).containsExactly("e", "m");
        assertThat(last.items()).extracting(ActivityItemResponse::type).containsExactly("e");
        assertThat(last.page().hasNext()).isFalse();
        assertThat(last.page().nextCursor()).isNull();
    }

    @Test
    void given_messageEntry_when_activity_then_messageLinkIsExposed() {
        // GIVEN
        knownContact();
        UUID messageId = UUID.randomUUID();
        ActivityItem linked =
                new ActivityItem(
                        "message",
                        messageId,
                        NOW,
                        "welcome",
                        Map.of(),
                        new ActivityItem.MessageLink(messageId, "welcome", "Hi"));
        ContactActivityService service =
                new ContactActivityService(contacts, List.of(source(List.of(linked))), PAGINATION);

        // WHEN
        PageResponse<ActivityItemResponse> page =
                service.activity(WORKSPACE, CONTACT, CursorRequest.first(10));

        // THEN
        assertThat(page.items().getFirst().messageId()).isEqualTo(messageId);
        assertThat(page.items().getFirst().templateKey()).isEqualTo("welcome");
        assertThat(page.items().getFirst().subject()).isEqualTo("Hi");
    }

    @Test
    void given_offsetPaging_when_activity_then_uncountedPage() {
        // GIVEN
        knownContact();
        ContactActivityService service =
                new ContactActivityService(
                        contacts,
                        List.of(source(List.of(item("m", 3), item("m", 2), item("m", 1)))),
                        PAGINATION);

        // WHEN
        PageResponse<ActivityItemResponse> page = service.activity(WORKSPACE, CONTACT, 1, 2);

        // THEN
        assertThat(page.items())
                .extracting(ActivityItemResponse::occurredAt)
                .containsExactly(NOW.plusSeconds(1));
        assertThat(page.page().number()).isEqualTo(1);
        assertThat(page.page().hasNext()).isFalse();
    }

    @Test
    void given_unknownContact_when_activity_then_notFound() {
        // GIVEN
        when(contacts.find(WORKSPACE, CONTACT)).thenReturn(Optional.empty());
        ContactActivityService service =
                new ContactActivityService(contacts, List.of(), PAGINATION);

        // WHEN
        ApiException failure =
                catchThrowableOfType(
                        ApiException.class,
                        () -> service.activity(WORKSPACE, CONTACT, CursorRequest.first(20)));

        // THEN
        assertThat(failure.code()).isEqualTo(ErrorCode.NOT_FOUND);
    }

    @Test
    void given_malformedCursor_when_activity_then_validationFailed() {
        // GIVEN
        knownContact();
        ContactActivityService service =
                new ContactActivityService(contacts, List.of(), PAGINATION);

        // WHEN
        ApiException failure =
                catchThrowableOfType(
                        ApiException.class,
                        () ->
                                service.activity(
                                        WORKSPACE, CONTACT, new CursorRequest("not-a-cursor", 5)));

        // THEN
        assertThat(failure.code()).isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThat(failure.fieldErrors().getFirst().field()).isEqualTo("cursor");
    }

    @Test
    void given_pageBeyondDepth_when_activity_then_validationFailed() {
        // GIVEN
        knownContact();
        ContactActivityService service =
                new ContactActivityService(contacts, List.of(), PAGINATION);

        // WHEN
        ApiException failure =
                catchThrowableOfType(
                        ApiException.class, () -> service.activity(WORKSPACE, CONTACT, 20, 100));

        // THEN
        assertThat(failure.code()).isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThat(failure.fieldErrors().getFirst().field()).isEqualTo("page");
    }

    private void knownContact() {
        when(contacts.find(WORKSPACE, CONTACT))
                .thenReturn(Optional.of(MessagingFixtures.contact(true, ContactStatus.ACTIVE)));
    }

    /** A source that applies the cursor and limit to fixed entries like a database would. */
    private static ContactActivitySource source(List<ActivityItem> items) {
        return (workspaceId, contactId, before, limit) ->
                items.stream()
                        .sorted(ContactActivityService.NEWEST_FIRST)
                        .filter(item -> before == null || isOlder(item, before))
                        .limit(limit)
                        .toList();
    }

    private static boolean isOlder(ActivityItem item, KeysetCursor before) {
        ActivityItem marker = new ActivityItem("x", before.id(), before.at(), "x", Map.of());
        Comparator<ActivityItem> order = ContactActivityService.NEWEST_FIRST;

        return order.compare(item, marker) > 0;
    }

    private static ActivityItem item(String type, int seconds) {
        return new ActivityItem(type, UUID.randomUUID(), NOW.plusSeconds(seconds), type, Map.of());
    }
}
