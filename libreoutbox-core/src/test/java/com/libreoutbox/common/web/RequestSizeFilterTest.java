// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.common.error.ErrorResponses;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestSizeFilterTest {
    private final RequestSizeFilter filter =
            new RequestSizeFilter(10, new ErrorResponses(Clock.systemUTC()));

    @Test
    void given_smallBodyOrNoBody_when_filtering_then_passes() throws Exception {
        // GIVEN
        MockHttpServletRequest small = new MockHttpServletRequest("POST", "/api/v1/x");
        small.setContent(new byte[10]);
        MockHttpServletRequest empty = new MockHttpServletRequest("GET", "/api/v1/x");

        // WHEN
        MockHttpServletResponse smallResponse = run(small);
        MockHttpServletResponse emptyResponse = run(empty);

        // THEN
        assertThat(smallResponse.getStatus()).isEqualTo(200);
        assertThat(emptyResponse.getStatus()).isEqualTo(200);
    }

    @Test
    void given_oversizedOrChunkedBody_when_filtering_then_payloadTooLarge() throws Exception {
        // GIVEN
        MockHttpServletRequest large = new MockHttpServletRequest("POST", "/api/v1/x");
        large.setContent(new byte[11]);
        MockHttpServletRequest chunked = new MockHttpServletRequest("POST", "/api/v1/x");
        chunked.addHeader("Transfer-Encoding", "chunked");

        // WHEN
        MockHttpServletResponse largeResponse = run(large);
        MockHttpServletResponse chunkedResponse = run(chunked);

        // THEN
        assertThat(largeResponse.getStatus()).isEqualTo(413);
        assertThat(largeResponse.getContentAsString()).contains("PAYLOAD_TOO_LARGE");
        assertThat(chunkedResponse.getStatus()).isEqualTo(413);
    }

    private MockHttpServletResponse run(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> {});

        return response;
    }
}
