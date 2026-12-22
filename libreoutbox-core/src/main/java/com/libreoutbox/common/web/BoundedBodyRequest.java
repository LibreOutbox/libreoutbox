// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.web;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * Counts a body of unknown length while it is read and fails with {@link PayloadTooLargeException}
 * once it exceeds the limit. Nothing is buffered, so unauthenticated requests cost no memory. Form
 * parameters are parsed by the servlet container, which applies its own limit.
 */
final class BoundedBodyRequest extends HttpServletRequestWrapper {
    private final long maxBytes;
    private ServletInputStream input;
    private BufferedReader reader;

    BoundedBodyRequest(HttpServletRequest request, long maxBytes) {
        super(request);
        this.maxBytes = maxBytes;
    }

    @Override
    public ServletInputStream getInputStream() throws IOException {
        if (input == null) {
            input = new BoundedInputStream(super.getInputStream(), maxBytes);
        }

        return input;
    }

    @Override
    public BufferedReader getReader() throws IOException {
        if (reader == null) {
            String encoding = getCharacterEncoding();
            Charset charset = encoding == null ? StandardCharsets.UTF_8 : Charset.forName(encoding);
            reader = new BufferedReader(new InputStreamReader(getInputStream(), charset));
        }

        return reader;
    }

    private static final class BoundedInputStream extends ServletInputStream {
        private final ServletInputStream source;
        private final long maxBytes;
        private long count;

        private BoundedInputStream(ServletInputStream source, long maxBytes) {
            this.source = source;
            this.maxBytes = maxBytes;
        }

        @Override
        public int read() throws IOException {
            int value = source.read();

            if (value >= 0) {
                count(1);
            }

            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int read = source.read(buffer, offset, length);

            if (read > 0) {
                count(read);
            }

            return read;
        }

        private void count(int read) throws PayloadTooLargeException {
            count += read;

            if (count > maxBytes) {
                throw new PayloadTooLargeException(maxBytes);
            }
        }

        @Override
        public int available() throws IOException {
            return source.available();
        }

        @Override
        public void close() throws IOException {
            source.close();
        }

        @Override
        public boolean isFinished() {
            return source.isFinished();
        }

        @Override
        public boolean isReady() {
            return source.isReady();
        }

        @Override
        public void setReadListener(ReadListener listener) {
            source.setReadListener(listener);
        }
    }
}
