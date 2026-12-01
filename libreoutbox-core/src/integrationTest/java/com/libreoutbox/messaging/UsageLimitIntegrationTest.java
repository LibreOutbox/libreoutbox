// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.spi.usage.UsageGate;
import com.libreoutbox.spi.usage.UsageLimitExceededException;
import com.libreoutbox.spi.usage.UsageMeter;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.ResultActions;

@Import(UsageLimitIntegrationTest.LimitedUsage.class)
class UsageLimitIntegrationTest extends MessagingTestBase {
    static final AtomicBoolean EXHAUSTED = new AtomicBoolean();

    @AfterEach
    void resetAllowance() {
        EXHAUSTED.set(false);
    }

    @Test
    void given_exhaustedAllowance_when_send_then_usageLimitReachedAndNothingStored()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        EXHAUSTED.set(true);

        // WHEN
        ResultActions result = send(owner, "welcome", "ada@example.com");

        // THEN
        result.andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.error.code").value("USAGE_LIMIT_REACHED"));
        mvc.perform(owner.get("/api/v1/messages")).andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void given_exhaustedAllowance_when_sendToSuppressedAddress_then_suppressedWithoutUsage()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        mvc.perform(
                        owner.post("/api/v1/suppressions")
                                .content(
                                        Bodies.json(
                                                "email", "ada@example.com", "reason", "MANUAL")))
                .andExpect(status().isCreated());
        EXHAUSTED.set(true);

        // WHEN
        ResultActions result = send(owner, "welcome", "ada@example.com");

        // THEN
        result.andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("SUPPRESSED"));
    }

    @TestConfiguration
    static class LimitedUsage {
        @Bean
        UsageGate limitedUsageGate() {
            return new UsageGate() {
                @Override
                public void consume(
                        String billingRef, UsageMeter meter, long amount, String idempotencyKey) {
                    if (EXHAUSTED.get() && meter == UsageMeter.EMAILS) {
                        throw new UsageLimitExceededException(
                                "The monthly email allowance is used up.");
                    }
                }

                @Override
                public boolean allows(String billingRef, UsageMeter meter, long amount) {
                    return !EXHAUSTED.get();
                }
            };
        }
    }
}
