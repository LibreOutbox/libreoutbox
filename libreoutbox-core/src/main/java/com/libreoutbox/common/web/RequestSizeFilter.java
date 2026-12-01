// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.web;

import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.error.ErrorResponses;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Rejects request bodies larger than the configured limit before they are read. Requests without a
 * declared length (chunked) are rejected too, because the body size cannot be bounded up front.
 */
public class RequestSizeFilter extends OncePerRequestFilter {
    private final long maxBytes;
    private final ErrorResponses errors;

    public RequestSizeFilter(long maxBytes, ErrorResponses errors) {
        this.maxBytes = maxBytes;
        this.errors = errors;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long length = request.getContentLengthLong();
        boolean hasBody = length > 0 || request.getHeader("Transfer-Encoding") != null;

        if (hasBody && (length < 0 || length > maxBytes)) {
            errors.write(request, response, ErrorCode.PAYLOAD_TOO_LARGE);

            return;
        }

        chain.doFilter(request, response);
    }
}
