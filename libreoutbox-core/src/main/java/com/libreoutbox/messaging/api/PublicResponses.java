// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api;

import com.libreoutbox.common.crypto.Hashes;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.util.HtmlUtils;

/**
 * Responses of the unauthenticated unsubscribe and tracking endpoints: small self-contained HTML
 * pages (no scripts, no external assets, every dynamic value HTML-escaped) and the headers every
 * public response carries:
 *
 * <ul>
 *   <li>{@code Content-Security-Policy}: nothing may load except the page's own inline style, which
 *       is allowed by its hash; forms may only post back to LibreOutbox; no framing.
 *   <li>{@code Referrer-Policy: no-referrer}: the token in the URL never leaks to other sites, also
 *       not through click redirects.
 *   <li>{@code Cache-Control: no-store} and {@code X-Content-Type-Options: nosniff}.
 * </ul>
 */
final class PublicResponses {
    static final String STYLE =
            "body{font-family:system-ui,-apple-system,'Segoe UI',Roboto,sans-serif;"
                    + "background:#f6f7f9;color:#1f2328;margin:0;padding:48px 16px}"
                    + "main{max-width:480px;margin:0 auto;background:#fff;border:1px solid #d0d7de;"
                    + "border-radius:8px;padding:32px}"
                    + "h1{font-size:20px;margin:0 0 12px}p{line-height:1.5;margin:0 0 16px}"
                    + "button{font:inherit;padding:8px 16px;border-radius:6px;"
                    + "border:1px solid #1f2328;background:#1f2328;color:#fff;cursor:pointer}";

    static final String PAGE_POLICY =
            "default-src 'none'; style-src '"
                    + styleHash()
                    + "'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'";

    static final String RESOURCE_POLICY =
            "default-src 'none'; frame-ancestors 'none'; base-uri 'none'";

    private PublicResponses() {}

    /** An HTML page with the title and paragraphs (plain text, escaped here). */
    static ResponseEntity<String> page(
            HttpStatus status, String title, String form, String... paragraphs) {
        StringBuilder body = new StringBuilder();

        for (String paragraph : paragraphs) {
            body.append("<p>").append(HtmlUtils.htmlEscape(paragraph)).append("</p>");
        }

        String html =
                "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\">"
                        + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                        + "<meta name=\"robots\" content=\"noindex\">"
                        + "<title>"
                        + HtmlUtils.htmlEscape(title)
                        + "</title><style>"
                        + STYLE
                        + "</style></head><body><main><h1>"
                        + HtmlUtils.htmlEscape(title)
                        + "</h1>"
                        + body
                        + form
                        + "</main></body></html>";

        return ResponseEntity.status(status)
                .headers(headers(PAGE_POLICY))
                .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .body(html);
    }

    /** The security headers of every public response. */
    static HttpHeaders headers(String contentSecurityPolicy) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Content-Security-Policy", contentSecurityPolicy);
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("Referrer-Policy", "no-referrer");
        headers.setCacheControl(CacheControl.noStore());
        headers.setPragma("no-cache");

        return headers;
    }

    private static String styleHash() {
        byte[] digest = Hashes.sha256(STYLE.getBytes(StandardCharsets.UTF_8));

        return "sha256-" + Base64.getEncoder().encodeToString(digest);
    }
}
