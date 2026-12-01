// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import org.junit.jupiter.api.Test;

/** Provider rate limits are token buckets on the delivery lane, shared by every worker. */
class RateLimitIntegrationTest extends MessagingTestBase {

    @Test
    void given_moreMessagesThanTheProviderRate_when_processQueue_then_restWaitForTokens()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String providerId = smtpProvider(owner);
        mvc.perform(
                        owner.patch("/api/v1/providers/{id}", providerId)
                                .content(Bodies.json("maxSendsPerSecond", 3)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maxSendsPerSecond").value(3));
        welcomeTemplate(owner);

        for (int index = 0; index < 5; index++) {
            sendOk(owner, "welcome", "user" + index + "@example.com");
        }

        // WHEN
        int first = worker.processQueueOnce();
        int immediately = worker.processQueueOnce();
        Thread.sleep(1100);
        deliverAll();

        // THEN
        assertThat(first).isEqualTo(3);
        assertThat(immediately).isZero();
        assertThat(received()).hasSize(5);
        mvc.perform(owner.get("/api/v1/messages?status=QUEUED"))
                .andExpect(jsonPath("$.items.length()").value(0));
    }
}
