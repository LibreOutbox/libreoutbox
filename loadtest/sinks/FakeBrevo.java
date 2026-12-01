// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Load-test stand-in for Brevo's transactional API: {@code POST /v3/smtp/email} answers {@code 201
 * {"messageId": "<...>"}} after an optional {@code LATENCY_MS} delay (simulating the provider's
 * response time), and discards the request. Every other path answers 404. Prints the accepted
 * count and rate every 10 seconds. Run with {@code java FakeBrevo.java} on a JDK image.
 */
public final class FakeBrevo {
    private static final AtomicLong ACCEPTED = new AtomicLong();

    private FakeBrevo() {}

    public static void main(String[] args) throws IOException {
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        long latency = Long.parseLong(System.getenv().getOrDefault("LATENCY_MS", "0"));
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 1024);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", exchange -> handle(exchange, latency));
        server.start();
        System.out.println("Fake Brevo listening on " + port + ", latency " + latency + " ms");
        report();
    }

    private static void handle(HttpExchange exchange, long latency) throws IOException {
        try (exchange;
                InputStream body = exchange.getRequestBody()) {
            body.transferTo(OutputStream.nullOutputStream());

            if (!"POST".equals(exchange.getRequestMethod())
                    || !exchange.getRequestURI().getPath().equals("/v3/smtp/email")) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }

            if (latency > 0) {
                Thread.sleep(latency);
            }

            byte[] response =
                    ("{\"messageId\":\"<" + UUID.randomUUID() + "@smtp-relay.mailin.fr>\"}")
                            .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(201, response.length);
            exchange.getResponseBody().write(response);
            ACCEPTED.incrementAndGet();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private static void report() {
        long previous = 0;

        while (true) {
            try {
                Thread.sleep(10_000);
            } catch (InterruptedException exception) {
                return;
            }

            long current = ACCEPTED.get();
            System.out.printf(
                    "%s accepted=%d rate=%.1f/s%n",
                    Instant.now(), current, (current - previous) / 10.0);
            previous = current;
        }
    }
}
