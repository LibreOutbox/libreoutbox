// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.support.Bodies;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The two-step campaign launch guard of the MCP tools. */
class McpCampaignLaunchIntegrationTest extends CampaignTestBase {

    @Test
    @SuppressWarnings("unchecked")
    void given_preparedLaunch_when_confirmedWithToken_then_campaignLaunchesOnce() throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        contacts(fixture.owner(), 2);
        UUID campaignId = campaign(fixture);
        String token =
                (String)
                        oauth.connect(fixture.owner(), "campaigns:read", "campaigns:launch")
                                .get("access_token");
        Map<String, Object> prepared =
                oauth.callTool(
                        token,
                        "prepare_campaign_launch",
                        fixture.owner().workspaceId(),
                        Map.of("campaignId", campaignId.toString()));
        Map<String, Object> summary = (Map<String, Object>) prepared.get("structuredContent");
        String confirmation = (String) summary.get("confirmationToken");

        // WHEN
        Map<String, Object> confirmed =
                oauth.callTool(
                        token,
                        "confirm_campaign_launch",
                        fixture.owner().workspaceId(),
                        Map.of(
                                "campaignId",
                                campaignId.toString(),
                                "confirmationToken",
                                confirmation));
        Map<String, Object> again =
                oauth.callTool(
                        token,
                        "confirm_campaign_launch",
                        fixture.owner().workspaceId(),
                        Map.of(
                                "campaignId",
                                campaignId.toString(),
                                "confirmationToken",
                                confirmation));

        // THEN
        assertThat(statusOfDraftBefore(summary)).isEqualTo("DRAFT");
        assertThat(((Map<String, Object>) summary.get("audience")).get("eligible")).isEqualTo(2);
        assertThat(confirmed.get("isError")).isEqualTo(false);
        assertThat(statusOf(fixture.owner(), campaignId)).isIn("SENDING", "SCHEDULED");
        assertThat(again.get("isError")).isEqualTo(true);
        assertThat(again.toString()).contains("PRECONDITION_FAILED");
    }

    @Test
    @SuppressWarnings("unchecked")
    void given_campaignChangedAfterPreparation_when_confirmed_then_refused() throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        contacts(fixture.owner(), 1);
        UUID campaignId = campaign(fixture);
        String token =
                (String)
                        oauth.connect(fixture.owner(), "campaigns:write", "campaigns:launch")
                                .get("access_token");
        Map<String, Object> summary =
                (Map<String, Object>)
                        oauth.callTool(
                                        token,
                                        "prepare_campaign_launch",
                                        fixture.owner().workspaceId(),
                                        Map.of("campaignId", campaignId.toString()))
                                .get("structuredContent");
        mvc.perform(
                fixture.owner()
                        .patch("/api/v1/campaigns/{id}", campaignId)
                        .content(Bodies.json("name", "Renamed")));

        // WHEN
        Map<String, Object> confirmed =
                oauth.callTool(
                        token,
                        "confirm_campaign_launch",
                        fixture.owner().workspaceId(),
                        Map.of(
                                "campaignId", campaignId.toString(),
                                "confirmationToken", summary.get("confirmationToken")));

        // THEN
        assertThat(confirmed.get("isError")).isEqualTo(true);
        assertThat(confirmed.toString()).contains("changed");
        assertThat(statusOf(fixture.owner(), campaignId)).isEqualTo("DRAFT");
    }

    @SuppressWarnings("unchecked")
    private static Object statusOfDraftBefore(Map<String, Object> summary) {
        return ((Map<String, Object>) summary.get("campaign")).get("status");
    }
}
