// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.audiences.api.dto.AudienceResponse;
import com.libreoutbox.audiences.model.AudienceEstimate;
import com.libreoutbox.audiences.service.AudienceEvaluationService;
import com.libreoutbox.audiences.service.AudienceService;
import com.libreoutbox.campaigns.api.dto.CampaignResponse;
import com.libreoutbox.campaigns.api.dto.LaunchCampaignRequest;
import com.libreoutbox.campaigns.model.CampaignStatus;
import com.libreoutbox.campaigns.service.CampaignLaunchService;
import com.libreoutbox.campaigns.service.CampaignService;
import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.mcp.config.McpProperties;
import com.libreoutbox.mcp.entity.McpConfirmation;
import com.libreoutbox.mcp.repository.McpConfirmationRepository;
import com.libreoutbox.templates.api.dto.TemplateResponse;
import com.libreoutbox.templates.service.TemplateService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;

@ExtendWith(MockitoExtension.class)
class CampaignLaunchConfirmationsTest {
    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID CREDENTIAL = UUID.randomUUID();
    private static final UUID CAMPAIGN = UUID.randomUUID();
    private static final UUID TEMPLATE = UUID.randomUUID();
    private static final UUID AUDIENCE = UUID.randomUUID();

    @Mock private McpConfirmationRepository confirmations;
    @Mock private CampaignService campaigns;
    @Mock private CampaignLaunchService launches;
    @Mock private AudienceService audiences;
    @Mock private AudienceEvaluationService evaluation;
    @Mock private TemplateService templates;

    private CampaignLaunchConfirmations service;

    @BeforeEach
    void setUp() {
        service =
                new CampaignLaunchConfirmations(
                        confirmations,
                        campaigns,
                        launches,
                        audiences,
                        evaluation,
                        templates,
                        new McpProperties(
                                true,
                                null,
                                List.of(),
                                300,
                                Duration.ofMinutes(15),
                                "LibreOutbox",
                                null,
                                null,
                                null,
                                null,
                                null,
                                null),
                        Clock.fixed(NOW, ZoneOffset.UTC),
                        mock(PlatformTransactionManager.class));
    }

    @Test
    void given_draftCampaign_when_prepared_then_tokenIsStoredHashedAndNothingIsLaunched() {
        // GIVEN
        when(campaigns.get(WORKSPACE, CAMPAIGN)).thenReturn(campaign(CampaignStatus.DRAFT, NOW));
        when(templates.get(WORKSPACE, TEMPLATE)).thenReturn(template(3));
        when(audiences.get(WORKSPACE, AUDIENCE)).thenReturn(audience());
        when(evaluation.estimate(eq(WORKSPACE), any()))
                .thenReturn(new AudienceEstimate(10, 8, 1, 1));

        // WHEN
        var preparation = service.prepare(WORKSPACE, CREDENTIAL, CAMPAIGN, null);

        // THEN
        assertThat(preparation.confirmationToken()).startsWith("lomc_");
        assertThat(preparation.audience().eligible()).isEqualTo(8);
        assertThat(preparation.instructions()).contains("explicitly approves");
        verify(confirmations).save(any(McpConfirmation.class));
        verify(launches, never()).launch(any(), any(), any(), any());
    }

    @Test
    void given_unpublishedTemplateOrEmptyAudience_when_prepared_then_preconditionFails() {
        // GIVEN
        when(campaigns.get(WORKSPACE, CAMPAIGN)).thenReturn(campaign(CampaignStatus.DRAFT, NOW));
        when(templates.get(WORKSPACE, TEMPLATE)).thenReturn(template(null));

        // WHEN
        // THEN
        assertThatThrownBy(() -> service.prepare(WORKSPACE, CREDENTIAL, CAMPAIGN, null))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).code())
                .isEqualTo(ErrorCode.PRECONDITION_FAILED);
    }

    @Test
    void given_sendingCampaign_when_prepared_then_conflict() {
        // GIVEN
        when(campaigns.get(WORKSPACE, CAMPAIGN)).thenReturn(campaign(CampaignStatus.SENDING, NOW));

        // WHEN
        // THEN
        assertThatThrownBy(() -> service.prepare(WORKSPACE, CREDENTIAL, CAMPAIGN, null))
                .extracting(e -> ((ApiException) e).code())
                .isEqualTo(ErrorCode.CONFLICT);
    }

    @Test
    void given_validToken_when_confirmed_then_launchedWithTheApprovedCount() {
        // GIVEN
        McpConfirmation confirmation = confirmation(CREDENTIAL, NOW);
        when(confirmations.findLocked(Hashes.sha256Hex("lomc_t"), WORKSPACE))
                .thenReturn(Optional.of(confirmation));
        when(campaigns.get(WORKSPACE, CAMPAIGN)).thenReturn(campaign(CampaignStatus.DRAFT, NOW));

        // WHEN
        service.confirm(WORKSPACE, CREDENTIAL, CAMPAIGN, "lomc_t");

        // THEN
        ArgumentCaptor<Runnable> beforeLaunch = ArgumentCaptor.forClass(Runnable.class);
        verify(launches)
                .launch(
                        eq(WORKSPACE),
                        eq(CAMPAIGN),
                        eq(new LaunchCampaignRequest(null, 8L)),
                        beforeLaunch.capture());
        assertThat(confirmation.getUsedAt()).isNull();
        beforeLaunch.getValue().run();
        assertThat(confirmation.getUsedAt()).isEqualTo(NOW);
    }

    @Test
    void given_otherCredentialOrChangedCampaign_when_confirmed_then_refused() {
        // GIVEN
        when(confirmations.findLocked(anyString(), eq(WORKSPACE)))
                .thenReturn(Optional.of(confirmation(UUID.randomUUID(), NOW)))
                .thenReturn(Optional.of(confirmation(CREDENTIAL, NOW)));
        when(campaigns.get(WORKSPACE, CAMPAIGN))
                .thenReturn(campaign(CampaignStatus.DRAFT, NOW.plusSeconds(5)));

        // WHEN
        // THEN
        assertThatThrownBy(() -> service.confirm(WORKSPACE, CREDENTIAL, CAMPAIGN, "lomc_t"))
                .hasMessageContaining("invalid");
        assertThatThrownBy(() -> service.confirm(WORKSPACE, CREDENTIAL, CAMPAIGN, "lomc_t"))
                .hasMessageContaining("changed");
        verify(launches, never()).launch(any(), any(), any(), any());
    }

    private static McpConfirmation confirmation(UUID credential, Instant updatedAt) {
        return new McpConfirmation(
                WORKSPACE,
                "hash",
                "campaign.launch",
                CAMPAIGN,
                updatedAt,
                credential,
                8,
                null,
                NOW.plusSeconds(600));
    }

    private static CampaignResponse campaign(CampaignStatus status, Instant updatedAt) {
        return new CampaignResponse(
                CAMPAIGN,
                "November",
                status,
                null,
                TEMPLATE,
                "news",
                null,
                AUDIENCE,
                null,
                Map.of(),
                60,
                null,
                null,
                null,
                null,
                null,
                0,
                false,
                UUID.randomUUID(),
                NOW,
                updatedAt);
    }

    private static TemplateResponse template(Integer revision) {
        return new TemplateResponse(
                TEMPLATE,
                "news",
                "News",
                null,
                "Hi",
                null,
                "<p>Hi</p>",
                null,
                revision,
                null,
                false,
                List.of(),
                List.of(),
                NOW,
                NOW);
    }

    private static AudienceResponse audience() {
        return new AudienceResponse(
                AUDIENCE, "everyone", "Everyone", null, Map.of(), null, NOW, NOW);
    }
}
