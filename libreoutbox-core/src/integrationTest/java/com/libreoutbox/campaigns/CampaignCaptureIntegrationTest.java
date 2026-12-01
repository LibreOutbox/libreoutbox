// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.support.Bodies;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/** Capture in small pages, one page per cycle, so tests can act between capture steps. */
@TestPropertySource(
        properties = {
            "libreoutbox.campaigns.capture-batch-size=2",
            "libreoutbox.campaigns.capture-pages-per-cycle=1"
        })
class CampaignCaptureIntegrationTest extends CampaignTestBase {

    @Test
    void given_smallCapturePages_when_dispatchRepeatedly_then_captureResumesWithoutDuplicates()
            throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        contacts(fixture.owner(), 5);
        UUID id = campaign(fixture);
        launchOk(fixture.owner(), id, 5);

        // WHEN
        dispatcher.dispatchOnce();
        long afterFirst = number(campaignBody(fixture.owner(), id), "capturedRecipients");
        contact(fixture.owner(), "late@example.com", true);
        dispatcher.dispatchOnce();
        long afterSecond = number(campaignBody(fixture.owner(), id), "capturedRecipients");
        dispatcher.dispatchOnce();
        dispatcher.dispatchOnce();

        // THEN
        assertThat(afterFirst).isEqualTo(2);
        assertThat(afterSecond).isEqualTo(4);
        Map<String, Object> campaign = campaignBody(fixture.owner(), id);
        assertThat(campaign.get("status")).isEqualTo("COMPLETED");
        assertThat(number(campaign, "capturedRecipients")).isEqualTo(6);
        assertThat(
                        jdbc.queryForObject(
                                "select count(distinct contact_id) from libreoutbox.campaign_recipients"
                                        + " where campaign_id = ?",
                                Long.class,
                                id))
                .isEqualTo(6);
        assertThat(messageIds(id)).hasSize(6);
    }

    @Test
    void given_capturedContactSuppressedBeforeDispatch_when_dispatch_then_recipientIsSkipped()
            throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        contacts(fixture.owner(), 3);
        UUID id = campaign(fixture);
        launchOk(fixture.owner(), id, 3);
        dispatcher.dispatchOnce();
        mvc.perform(
                        fixture.owner()
                                .post("/api/v1/suppressions")
                                .content(
                                        Bodies.json("email", "c1@example.com", "reason", "MANUAL")))
                .andExpect(status().isCreated());

        // WHEN
        dispatcher.dispatchOnce();
        deliverAll();

        // THEN
        mvc.perform(fixture.owner().get("/api/v1/campaigns/{id}/recipients?status=SKIPPED", id))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].email").value("c1@example.com"))
                .andExpect(jsonPath("$.items[0].skipReason").value("SUPPRESSED"))
                .andExpect(jsonPath("$.items[0].messageId").isNotEmpty());
        Map<String, Object> report = report(fixture.owner(), id);
        assertThat(number(report, "skipped")).isEqualTo(1);
        assertThat(number(report, "sent")).isEqualTo(2);
        assertThat(report.get("status")).isEqualTo("COMPLETED");
        assertThat(SMTP.getReceivedMessages()).hasSize(2);
        assertThat(List.of(SMTP.getReceivedMessages()[0].getAllRecipients()[0].toString()))
                .doesNotContain("c1@example.com");
    }
}
