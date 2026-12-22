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
 * Rejects request bodies larger than the configured limit: before they are read when the request
 * declares its length, otherwise (chunked) as soon as reading passes the limit.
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

        if (length > maxBytes) {
            errors.write(request, response, ErrorCode.PAYLOAD_TOO_LARGE);

            return;
        }

        if (length >= 0) {
            chain.doFilter(request, response);

            return;
        }

        filterUnknownLength(request, response, chain);
    }

    /** Controllers answer an oversized body through the exception handler, filters through this. */
    private void filterUnknownLength(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            chain.doFilter(new BoundedBodyRequest(request, maxBytes), response);
        } catch (PayloadTooLargeException tooLarge) {
            if (response.isCommitted()) {
                throw tooLarge;
            }

            response.resetBuffer();
            errors.write(request, response, ErrorCode.PAYLOAD_TOO_LARGE);
        }
    }
}
