// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import jakarta.mail.internet.MimeMessage;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;

class ActivityAndStatsIntegrationTest extends MessagingTestBase {
    private static final Pattern CLICK = Pattern.compile("/t/c/([A-Za-z0-9_-]{43})/0");

    @Test
    void given_messagesAndEvents_when_activity_then_mergedNewestFirstWithoutEmailEvents()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        UUID contactId = contact(owner, "ada@example.com", true);
        UUID messageId = sendOk(owner, "welcome", "ada@example.com");
        deliverAll();
        mvc.perform(
                        owner.post("/api/v1/events")
                                .content(
                                        Bodies.json(
                                                "name",
                                                "order.completed",
                                                "contact",
                                                Map.of("id", contactId))))
                .andExpect(status().isAccepted());

        // WHEN
        ResultActions result = mvc.perform(owner.get("/api/v1/contacts/{id}/activity", contactId));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(4))
                .andExpect(jsonPath("$.items", hasSize(4)))
                .andExpect(jsonPath("$.items[0].type").value("event"))
                .andExpect(jsonPath("$.items[0].title").value("order.completed"))
                .andExpect(jsonPath("$.items[1].type").value("message_event"))
                .andExpect(jsonPath("$.items[1].title").value("SENT"))
                .andExpect(jsonPath("$.items[2].type").value("message"))
                .andExpect(jsonPath("$.items[2].details.messageId").value(messageId.toString()))
                .andExpect(jsonPath("$.items[2].details.status").value("SENT"))
                .andExpect(jsonPath("$.items[2].details.subject").value("Welcome, Ada!"))
                .andExpect(jsonPath("$.items[2].messageId").value(messageId.toString()))
                .andExpect(jsonPath("$.items[2].templateKey").value("welcome"))
                .andExpect(jsonPath("$.items[2].subject").value("Welcome, Ada!"))
                .andExpect(jsonPath("$.items[1].messageId").value(messageId.toString()))
                .andExpect(jsonPath("$.items[1].subject").value("Welcome, Ada!"))
                .andExpect(jsonPath("$.items[0].messageId").doesNotExist())
                .andExpect(jsonPath("$.items[3].type").value("event"))
                .andExpect(jsonPath("$.items[3].title").value("contact.created"));
        String cursor =
                (String)
                        ((Map<?, ?>)
                                        Bodies.read(
                                                        mvc.perform(
                                                                owner.get(
                                                                        "/api/v1/contacts/{id}/activity?size=3",
                                                                        contactId)))
                                                .get("page"))
                                .get("nextCursor");
        mvc.perform(
                        owner.get(
                                "/api/v1/contacts/{id}/activity?size=3&cursor={cursor}",
                                contactId,
                                cursor))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].title").value("contact.created"))
                .andExpect(jsonPath("$.page.hasNext").value(false));
    }

    @Test
    void given_activityRequests_when_outOfScopeOrDepth_then_rejected() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID contactId = contact(owner, "ada@example.com", true);
        Api.Session other = owner.inWorkspace(secondWorkspace(owner));
        String noContacts = api.apiKey(owner, "messages:read");

        // WHEN
        ResultActions crossWorkspace =
                mvc.perform(other.get("/api/v1/contacts/{id}/activity", contactId));
        ResultActions tooDeep =
                mvc.perform(
                        owner.get("/api/v1/contacts/{id}/activity?cursor=not-a-cursor", contactId));
        ResultActions forbidden =
                mvc.perform(Api.keyGet(noContacts, "/api/v1/contacts/" + contactId + "/activity"));
        ResultActions anonymous = mvc.perform(get("/api/v1/contacts/{id}/activity", contactId));

        // THEN
        crossWorkspace.andExpect(status().isNotFound());
        tooDeep.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("cursor"));
        forbidden.andExpect(status().isForbidden());
        anonymous.andExpect(status().isUnauthorized());
    }

    @Test
    void given_sentOpenedAndClickedMessages_when_overview_then_totalsAndTodayInSeries()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        newsTemplate(owner);
        welcomeTemplate(owner);
        contact(owner, "ada@example.com", true);
        sendOk(owner, "news", "ada@example.com");
        sendOk(owner, "welcome", "bob@example.com");
        deliverAll();
        String token = trackingToken();
        mvc.perform(get("/api/t/o/{token}", token));
        mvc.perform(get("/api/t/o/{token}", token).header("User-Agent", "Mozilla/5.0"));
        mvc.perform(get("/api/t/c/{token}/0", token));

        // WHEN
        ResultActions result = mvc.perform(owner.get("/api/v1/stats/overview?days=7"));

        // THEN
        String today = LocalDate.now(ZoneOffset.UTC).toString();
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.sent").value(2))
                .andExpect(jsonPath("$.totals.delivered").value(2))
                .andExpect(jsonPath("$.totals.opened").value(1))
                .andExpect(jsonPath("$.totals.clicked").value(1))
                .andExpect(jsonPath("$.totals.bounced").value(0))
                .andExpect(jsonPath("$.totals.failed").value(0))
                .andExpect(jsonPath("$.contacts").value(2))
                .andExpect(jsonPath("$.activeSequences").value(0))
                .andExpect(jsonPath("$.series", hasSize(7)))
                .andExpect(jsonPath("$.series[6].date").value(today))
                .andExpect(jsonPath("$.series[6].sent").value(2))
                .andExpect(jsonPath("$.series[6].opened").value(1))
                .andExpect(jsonPath("$.series[6].clicked").value(1))
                .andExpect(jsonPath("$.series[0].sent").value(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "91", "abc"})
    void given_invalidDays_when_overview_then_validationFailed(String days) throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        ResultActions result = mvc.perform(owner.get("/api/v1/stats/overview?days=" + days));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
    }

    @Test
    void given_scopesAndWorkspaces_when_overview_then_permissionAndIsolationApply()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        sendOk(owner, "welcome", "ada@example.com");
        deliverAll();
        Api.Session other = owner.inWorkspace(secondWorkspace(owner));
        String noStats = api.apiKey(owner, "messages:read");
        String stats = api.apiKey(owner, "stats:read");

        // WHEN
        ResultActions isolated = mvc.perform(other.get("/api/v1/stats/overview"));
        ResultActions forbidden = mvc.perform(Api.keyGet(noStats, "/api/v1/stats/overview"));
        ResultActions allowed = mvc.perform(Api.keyGet(stats, "/api/v1/stats/overview"));

        // THEN
        isolated.andExpect(jsonPath("$.totals.sent").value(0))
                .andExpect(jsonPath("$.series", hasSize(30)));
        forbidden.andExpect(status().isForbidden());
        allowed.andExpect(status().isOk()).andExpect(jsonPath("$.totals.sent").value(1));
    }

    private String trackingToken() throws Exception {
        for (MimeMessage email : received()) {
            Matcher click = CLICK.matcher(html(email));

            if (click.find()) {
                return click.group(1);
            }
        }

        throw new AssertionError("No tracked email received");
    }
}
