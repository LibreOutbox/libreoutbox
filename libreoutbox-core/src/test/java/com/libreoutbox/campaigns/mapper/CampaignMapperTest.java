// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.campaigns.api.dto.CampaignGuardrailsRequest;
import com.libreoutbox.campaigns.model.Guardrails;
import org.junit.jupiter.api.Test;

class CampaignMapperTest {
    private static final Guardrails CURRENT = new Guardrails(0.05, 0.003, 100);

    @Test
    void given_partialRequest_when_merge_then_onlyGivenThresholdsChange() {
        // GIVEN
        CampaignGuardrailsRequest request = new CampaignGuardrailsRequest(null, 0.01, null);

        // WHEN
        Guardrails merged = CampaignMapper.merge(CURRENT, request);
        Guardrails unchanged = CampaignMapper.merge(CURRENT, null);
        Guardrails replaced =
                CampaignMapper.merge(CURRENT, new CampaignGuardrailsRequest(0.1, 0.2, 5));

        // THEN
        assertThat(merged).isEqualTo(new Guardrails(0.05, 0.01, 100));
        assertThat(unchanged).isEqualTo(CURRENT);
        assertThat(replaced).isEqualTo(new Guardrails(0.1, 0.2, 5));
    }
}
