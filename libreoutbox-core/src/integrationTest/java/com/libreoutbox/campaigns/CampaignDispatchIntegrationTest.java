// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.campaigns.model.CampaignRef;
import com.libreoutbox.campaigns.service.CampaignClaimer;
import com.libreoutbox.messaging.model.MessageEventType;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class CampaignDispatchIntegrationTest extends CampaignTestBase {
    @Autowired private CampaignClaimer claimer;

    @Test
    void given_launchedCampaign_when_dispatch_then_recipientsCapturedSentAndCompleted()
            throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        Api.Session owner = fixture.owner();
        List<UUID> ids = contacts(owner, 3);
        contact(owner, "unsubscribed@example.com", false);
        UUID id = campaign(fixture, "data", Map.of("offer", "Half price"));
        launchOk(owner, id, 3);

        // WHEN
        int claimed = dispatcher.dispatchOnce();
        deliverAll();

        // THEN
        assertThat(claimed).isEqualTo(1);
        Map<String, Object> campaign = campaignBody(owner, id);
        assertThat(campaign.get("status")).isEqualTo("COMPLETED");
        assertThat(number(campaign, "capturedRecipients")).isEqualTo(3);
        assertThat(campaign.get("audienceCaptured")).isEqualTo(true);
        assertThat(SMTP.getReceivedMessages()).hasSize(3);
        List<UUID> messages = messageIds(id);
        assertThat(messages).hasSize(3);
        mvc.perform(owner.get("/api/v1/messages/{id}", messages.getFirst()))
                .andExpect(jsonPath("$.origin").value("CAMPAIGN"))
                .andExpect(jsonPath("$.campaignId").value(id.toString()))
                .andExpect(jsonPath("$.contactId").value(ids.getFirst().toString()))
                .andExpect(jsonPath("$.idempotencyKey").value("campaign:" + id + ":" + ids.get(0)));
        mvc.perform(owner.get("/api/v1/campaigns/{id}/recipients?status=QUEUED", id))
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].email").value("c0@example.com"))
                .andExpect(jsonPath("$.items[0].messageId").isNotEmpty())
                .andExpect(jsonPath("$.items[0].messageStatus").value("SENT"));
        assertThat(dispatcher.dispatchOnce()).isZero();
    }

    @Test
    void given_templateEditedAfterLaunch_when_dispatch_then_pinnedRevisionIsSent()
            throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        Api.Session owner = fixture.owner();
        String templateId =
                publishedTemplate(
                        owner,
                        "promo",
                        "MARKETING",
                        "{{default data.offer \"\"}} at {{default campaign.name \"\"}}",
                        NEWS_HTML);
        contact(owner, "ada@example.com", true);
        UUID id =
                campaign(
                        new Fixture(owner, templateId, fixture.audienceId()),
                        "data",
                        Map.of("offer", "Half price"));
        launchOk(owner, id, 1);
        mvc.perform(
                        owner.patch("/api/v1/templates/{id}", templateId)
                                .content(Bodies.json("subject", "Changed")))
                .andExpect(status().isOk());
        mvc.perform(owner.post("/api/v1/templates/{id}/publish", templateId))
                .andExpect(status().isOk());

        // WHEN
        dispatcher.dispatchOnce();
        deliverAll();

        // THEN
        assertThat(SMTP.getReceivedMessages()[0].getSubject()).isEqualTo("Half price at November");
        UUID pinned = UUID.fromString((String) campaignBody(owner, id).get("templateRevisionId"));
        mvc.perform(owner.get("/api/v1/messages/{id}", messageIds(id).getFirst()))
                .andExpect(jsonPath("$.templateRevisionId").value(pinned.toString()));
    }

    @Test
    void given_paceOfTwoPerMinute_when_dispatchTwice_then_onlyTwoAreQueued() throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        contacts(fixture.owner(), 5);
        UUID id = campaign(fixture, "maxSendsPerMinute", 2);
        launchOk(fixture.owner(), id, 5);

        // WHEN
        dispatcher.dispatchOnce();
        dispatcher.dispatchOnce();

        // THEN
        Map<String, Object> report = report(fixture.owner(), id);
        assertThat(number(report, "recipients")).isEqualTo(5);
        assertThat(number(report, "queued")).isEqualTo(2);
        assertThat(number(report, "pending")).isEqualTo(3);
        assertThat(statusOf(fixture.owner(), id)).isEqualTo("SENDING");
    }

    @Test
    void given_sendingCampaign_when_cancel_then_pendingAndQueuedAreCancelledAndNothingIsSent()
            throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        contacts(fixture.owner(), 3);
        UUID id = campaign(fixture, "maxSendsPerMinute", 1);
        launchOk(fixture.owner(), id, 3);
        dispatcher.dispatchOnce();

        // WHEN
        mvc.perform(fixture.owner().post("/api/v1/campaigns/{id}/cancel", id))
                .andExpect(status().isOk());
        int claimed = dispatcher.dispatchOnce();
        deliverAll();

        // THEN
        assertThat(claimed).isZero();
        assertThat(SMTP.getReceivedMessages()).isEmpty();
        Map<String, Object> report = report(fixture.owner(), id);
        assertThat(number(report, "cancelled")).isEqualTo(3);
        assertThat(number(report, "pending")).isZero();
        assertThat(number(report, "queued")).isZero();
        mvc.perform(fixture.owner().get("/api/v1/campaigns/{id}/recipients?status=CANCELLED", id))
                .andExpect(jsonPath("$.items.length()").value(2));
    }

    @Test
    void given_highBounceRate_when_dispatch_then_campaignPausesUntilResumedWithNewThresholds()
            throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        Api.Session owner = fixture.owner();
        contacts(owner, 4);
        UUID id =
                campaign(
                        fixture,
                        "maxSendsPerMinute",
                        2,
                        "guardrails",
                        Map.of("minimumSubmitted", 2, "maxHardBounceRate", 0.4));
        launchOk(owner, id, 4);
        dispatcher.dispatchOnce();
        deliverAll();
        recordEvent(messageIds(id).getFirst(), MessageEventType.BOUNCED, false);

        // WHEN
        dispatcher.dispatchOnce();

        // THEN
        Map<String, Object> paused = campaignBody(owner, id);
        assertThat(paused.get("status")).isEqualTo("PAUSED");
        assertThat(paused.get("pauseReason")).isEqualTo("BOUNCE_RATE");
        mvc.perform(
                        owner.post("/api/v1/campaigns/{id}/resume", id)
                                .content(Bodies.json("guardrails", Map.of())))
                .andExpect(status().isOk());
        dispatcher.dispatchOnce();
        assertThat(campaignBody(owner, id).get("pauseReason")).isEqualTo("BOUNCE_RATE");
        mvc.perform(
                        owner.post("/api/v1/campaigns/{id}/resume", id)
                                .content(
                                        Bodies.json(
                                                "guardrails", Map.of("maxHardBounceRate", 0.6))))
                .andExpect(status().isOk());
        dispatcher.dispatchOnce();
        assertThat(statusOf(owner, id)).isEqualTo("SENDING");
        assertThat(
                        jdbc.queryForList(
                                "select action from libreoutbox.audit_events where target_id = ?",
                                String.class,
                                id.toString()))
                .contains("campaign.auto_paused");
    }

    @Test
    void given_scheduledCampaign_when_dispatchBeforeAndAfterStart_then_startsOnlyWhenDue()
            throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        contact(fixture.owner(), "ada@example.com", true);
        UUID id = campaign(fixture);
        mvc.perform(
                        fixture.owner()
                                .post("/api/v1/campaigns/{id}/launch", id)
                                .content(
                                        Bodies.json(
                                                "expectedRecipients",
                                                1,
                                                "scheduledAt",
                                                Instant.now().plusSeconds(3600).toString())))
                .andExpect(jsonPath("$.status").value("SCHEDULED"));

        // WHEN
        int early = dispatcher.dispatchOnce();
        jdbc.update(
                "update libreoutbox.campaigns set scheduled_at = ? where id = ?",
                Timestamp.from(Instant.now().minusSeconds(1)),
                id);
        int due = dispatcher.dispatchOnce();

        // THEN
        assertThat(early).isZero();
        assertThat(due).isEqualTo(1);
        Map<String, Object> campaign = campaignBody(fixture.owner(), id);
        assertThat(campaign.get("status")).isEqualTo("COMPLETED");
        assertThat(campaign.get("startedAt")).isNotNull();
    }

    @Test
    void given_templateDeletedAfterLaunch_when_dispatch_then_campaignPauses() throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        contact(fixture.owner(), "ada@example.com", true);
        UUID id = campaign(fixture);
        launchOk(fixture.owner(), id, 1);
        mvc.perform(fixture.owner().delete("/api/v1/templates/{id}", fixture.templateId()))
                .andExpect(status().isNoContent());

        // WHEN
        dispatcher.dispatchOnce();

        // THEN
        Map<String, Object> campaign = campaignBody(fixture.owner(), id);
        assertThat(campaign.get("status")).isEqualTo("PAUSED");
        assertThat(campaign.get("pauseReason")).isEqualTo("TEMPLATE_UNAVAILABLE");
        assertThat(number(report(fixture.owner(), id), "pending")).isEqualTo(1);
    }

    @Test
    void given_capturedContactErased_when_dispatch_then_recipientIsSkippedAnonymously()
            throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        List<UUID> ids = contacts(fixture.owner(), 2);
        UUID id = campaign(fixture, "maxSendsPerMinute", 1);
        launchOk(fixture.owner(), id, 2);
        dispatcher.dispatchOnce();

        // WHEN
        mvc.perform(fixture.owner().delete("/api/v1/contacts/{id}", ids.get(1)))
                .andExpect(status().isNoContent());

        // THEN
        mvc.perform(fixture.owner().get("/api/v1/campaigns/{id}/recipients?status=SKIPPED", id))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].skipReason").value("CONTACT_ERASED"))
                .andExpect(jsonPath("$.items[0].contactId").doesNotExist())
                .andExpect(jsonPath("$.items[0].email").doesNotExist());
        Map<String, Object> report = report(fixture.owner(), id);
        assertThat(number(report, "recipients")).isEqualTo(2);
        assertThat(number(report, "skipped")).isEqualTo(1);
    }

    @Test
    void given_liveClaim_when_claimAgain_then_campaignIsNotClaimedTwiceUntilReleased()
            throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        contact(fixture.owner(), "ada@example.com", true);
        UUID id = campaign(fixture);
        launchOk(fixture.owner(), id, 1);
        List<CampaignRef> first = claimer.claim();

        // WHEN
        List<CampaignRef> second = claimer.claim();
        claimer.release(first.getFirst());
        List<CampaignRef> third = claimer.claim();

        // THEN
        assertThat(first).extracting(CampaignRef::campaignId).containsExactly(id);
        assertThat(second).isEmpty();
        assertThat(third).extracting(CampaignRef::campaignId).containsExactly(id);
    }

    @Test
    void given_messagesInVariousStates_when_report_then_countsAndRatesMatch() throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        Api.Session owner = fixture.owner();
        contacts(owner, 4);
        UUID id = campaign(fixture);
        launchOk(owner, id, 4);
        dispatcher.dispatchOnce();
        deliverAll();
        List<UUID> messages = messageIds(id);
        recordEvent(messages.get(0), MessageEventType.OPENED, true);
        recordEvent(messages.get(1), MessageEventType.OPENED, false);
        recordEvent(messages.get(1), MessageEventType.OPENED, false);
        recordEvent(messages.get(1), MessageEventType.CLICKED, false);
        recordEvent(messages.get(2), MessageEventType.BOUNCED, false);
        recordEvent(messages.get(3), MessageEventType.UNSUBSCRIBED, false);
        mvc.perform(
                        owner.post("/api/v1/campaigns/{id}/test", id)
                                .content(Bodies.json("emails", List.of("c0@example.com"))))
                .andExpect(status().isOk());

        // WHEN
        Map<String, Object> report = report(owner, id);

        // THEN
        assertThat(report.get("status")).isEqualTo("COMPLETED");
        assertThat(number(report, "expectedRecipients")).isEqualTo(4);
        assertThat(number(report, "recipients")).isEqualTo(4);
        assertThat(number(report, "queued")).isZero();
        assertThat(number(report, "sent")).isEqualTo(4);
        assertThat(number(report, "submitted")).isEqualTo(4);
        assertThat(number(report, "delivered")).isEqualTo(4);
        assertThat(number(report, "opened")).isEqualTo(1);
        assertThat(number(report, "clicked")).isEqualTo(1);
        assertThat(number(report, "bounced")).isEqualTo(1);
        assertThat(number(report, "complained")).isZero();
        assertThat(number(report, "unsubscribed")).isEqualTo(1);
        @SuppressWarnings("unchecked")
        Map<String, Object> rates = (Map<String, Object>) report.get("rates");
        assertThat(rates.get("bouncedPerSubmitted")).isEqualTo(0.25);
        assertThat(rates.get("openedPerDelivered")).isEqualTo(0.25);
        assertThat(rates.get("clickedPerOpened")).isEqualTo(1.0);
        assertThat(rates.get("complainedPerSubmitted")).isEqualTo(0.0);
    }
}
