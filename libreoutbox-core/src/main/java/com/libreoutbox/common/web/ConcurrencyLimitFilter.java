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
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.springframework.http.HttpHeaders;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Bounds how many API and MCP requests ({@code /api/**}, {@code /mcp}) a node handles at once. With
 * virtual threads every request gets a thread, so nothing else limits concurrency: thousands of
 * requests would compete for a few pooled database connections, and requests that briefly need a
 * second connection (an isolated transaction, after-commit work) could hold every connection while
 * waiting for another one. Requests beyond the limit wait in line (cheap on a virtual thread); one
 * that waits longer than {@code maxWait} gets {@code 503} with {@code Retry-After}, so clients and
 * load balancers back off. Operational endpoints are never limited.
 */
public class ConcurrencyLimitFilter extends OncePerRequestFilter {
    private static final String API_PREFIX = "/api/";

    private final Semaphore permits;
    private final long maxWaitNanos;
    private final ErrorResponses errors;

    public ConcurrencyLimitFilter(int maxConcurrent, Duration maxWait, ErrorResponses errors) {
        this.permits = new Semaphore(maxConcurrent, true);
        this.maxWaitNanos = maxWait.toNanos();
        this.errors = errors;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();

        return !path.startsWith(API_PREFIX)
                && !path.equals(ApiPaths.MCP)
                && !path.startsWith(ApiPaths.MCP + "/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!acquire()) {
            response.setHeader(HttpHeaders.RETRY_AFTER, "1");
            errors.write(request, response, ErrorCode.SERVICE_UNAVAILABLE);

            return;
        }

        try {
            chain.doFilter(request, response);
        } finally {
            permits.release();
        }
    }

    private boolean acquire() {
        try {
            return permits.tryAcquire(maxWaitNanos, TimeUnit.NANOSECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();

            return false;
        }
    }

    /** Permits currently free (for tests and diagnostics). */
    int available() {
        return permits.availablePermits();
    }
}
