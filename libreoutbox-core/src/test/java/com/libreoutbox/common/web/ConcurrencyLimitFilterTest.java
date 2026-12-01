// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.common.error.ErrorResponses;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ConcurrencyLimitFilterTest {
    private final ConcurrencyLimitFilter filter =
            new ConcurrencyLimitFilter(
                    1, Duration.ofMillis(20), new ErrorResponses(Clock.systemUTC()));

    @Test
    void given_freePermit_when_filtering_then_passesAndReleasesPermit() throws Exception {
        // GIVEN
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/messages");

        // WHEN
        MockHttpServletResponse response = run(request);

        // THEN
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(filter.available()).isEqualTo(1);
    }

    @Test
    void given_limitReached_when_filtering_then_serviceUnavailableWithRetryAfter()
            throws Exception {
        // GIVEN
        AtomicReference<MockHttpServletResponse> nested = new AtomicReference<>();
        MockHttpServletRequest outer = new MockHttpServletRequest("GET", "/api/v1/contacts");

        // WHEN
        filter.doFilter(
                outer,
                new MockHttpServletResponse(),
                (request, response) ->
                        nested.set(run(new MockHttpServletRequest("GET", "/api/v1/contacts"))));

        // THEN
        assertThat(nested.get().getStatus()).isEqualTo(503);
        assertThat(nested.get().getHeader("Retry-After")).isEqualTo("1");
        assertThat(nested.get().getContentAsString()).contains("SERVICE_UNAVAILABLE");
        assertThat(filter.available()).isEqualTo(1);
    }

    @Test
    void given_limitReached_when_mcpRequest_then_serviceUnavailable() throws Exception {
        // GIVEN
        AtomicReference<MockHttpServletResponse> nested = new AtomicReference<>();
        MockHttpServletRequest outer = new MockHttpServletRequest("GET", "/api/v1/contacts");

        // WHEN
        filter.doFilter(
                outer,
                new MockHttpServletResponse(),
                (request, response) -> nested.set(run(new MockHttpServletRequest("POST", "/mcp"))));

        // THEN
        assertThat(nested.get().getStatus()).isEqualTo(503);
    }

    @Test
    void given_limitReached_when_operationalRequest_then_notLimited() throws Exception {
        // GIVEN
        AtomicReference<MockHttpServletResponse> nested = new AtomicReference<>();
        MockHttpServletRequest outer = new MockHttpServletRequest("GET", "/api/v1/contacts");

        // WHEN
        filter.doFilter(
                outer,
                new MockHttpServletResponse(),
                (request, response) ->
                        nested.set(run(new MockHttpServletRequest("GET", "/internal/health"))));

        // THEN
        assertThat(nested.get().getStatus()).isEqualTo(200);
    }

    private MockHttpServletResponse run(MockHttpServletRequest request) {
        MockHttpServletResponse response = new MockHttpServletResponse();

        try {
            filter.doFilter(request, response, (req, res) -> {});
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }

        return response;
    }
}
