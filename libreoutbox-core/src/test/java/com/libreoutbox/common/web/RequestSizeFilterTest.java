// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.common.error.ErrorResponses;
import jakarta.servlet.FilterChain;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.concurrent.atomic.AtomicReference;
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
    void given_oversizedDeclaredBody_when_filtering_then_payloadTooLargeWithoutReading()
            throws Exception {
        // GIVEN
        MockHttpServletRequest large = new MockHttpServletRequest("POST", "/api/v1/x");
        large.setContent(new byte[11]);

        // WHEN
        MockHttpServletResponse response = run(large);

        // THEN
        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(response.getContentAsString()).contains("PAYLOAD_TOO_LARGE");
    }

    @Test
    void given_bodyOfUnknownLengthWithinLimit_when_read_then_passesUnchanged() throws Exception {
        // GIVEN
        AtomicReference<byte[]> read = new AtomicReference<>();

        // WHEN
        MockHttpServletResponse response =
                run(
                        chunked("0123456789"),
                        (request, ignored) -> read.set(request.getInputStream().readAllBytes()));

        // THEN
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(read.get()).asString(StandardCharsets.UTF_8).isEqualTo("0123456789");
    }

    @Test
    void given_bodyOfUnknownLengthOverLimit_when_read_then_payloadTooLarge() throws Exception {
        // GIVEN
        FilterChain bytes = (request, ignored) -> request.getInputStream().readAllBytes();
        FilterChain single = (request, ignored) -> readSingly(request.getInputStream());
        FilterChain reader = (request, ignored) -> request.getReader().readLine();

        // WHEN
        MockHttpServletResponse bytesResponse = run(chunked("0123456789X"), bytes);
        MockHttpServletResponse singleResponse = run(chunked("0123456789X"), single);
        MockHttpServletResponse readerResponse = run(chunked("0123456789X"), reader);

        // THEN
        assertThat(bytesResponse.getStatus()).isEqualTo(413);
        assertThat(bytesResponse.getContentAsString()).contains("PAYLOAD_TOO_LARGE");
        assertThat(singleResponse.getStatus()).isEqualTo(413);
        assertThat(readerResponse.getStatus()).isEqualTo(413);
    }

    private static void readSingly(InputStream input) throws IOException {
        while (input.read() >= 0) {
            // Read to the end.
        }
    }

    private static MockHttpServletRequest chunked(String body) {
        MockHttpServletRequest request =
                new MockHttpServletRequest("POST", "/api/v1/x") {
                    @Override
                    public int getContentLength() {
                        return -1;
                    }

                    @Override
                    public long getContentLengthLong() {
                        return -1;
                    }
                };
        request.addHeader("Transfer-Encoding", "chunked");
        request.setContent(body.getBytes(StandardCharsets.UTF_8));

        return request;
    }

    private MockHttpServletResponse run(MockHttpServletRequest request) throws Exception {
        return run(request, (req, res) -> {});
    }

    private MockHttpServletResponse run(MockHttpServletRequest request, FilterChain chain)
            throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, chain);

        return response;
    }
}
