// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Load-test stand-in for Resend's API: {@code POST /emails} and {@code POST /emails/batch} answer
 * with ids after {@code LATENCY_MS}. Like Resend, it answers 429 to every request above {@code
 * REQUESTS_PER_SECOND} within a one-second window; a batch counts as one request. Prints requests,
 * rejected requests and accepted emails every 5 seconds. Run with {@code java FakeResend.java}.
 */
public final class FakeResend {
    private static final String REFERENCE = "\"libreoutbox_message_id\"";
    private static final AtomicLong REQUESTS = new AtomicLong();
    private static final AtomicLong REJECTED = new AtomicLong();
    private static final AtomicLong EMAILS = new AtomicLong();
    private static long window;
    private static int used;

    private FakeResend() {}

    public static void main(String[] args) throws IOException, InterruptedException {
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        long latency = Long.parseLong(System.getenv().getOrDefault("LATENCY_MS", "0"));
        int limit = Integer.parseInt(System.getenv().getOrDefault("REQUESTS_PER_SECOND", "10"));
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 1024);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/emails", exchange -> handle(exchange, latency, limit));
        server.start();
        System.out.println("Fake Resend on " + port + ", " + limit + " requests/s");
        report();
    }

    private static void handle(HttpExchange exchange, long latency, int limit) throws IOException {
        try (exchange) {
            String body =
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            REQUESTS.incrementAndGet();

            if (!withinLimit(limit)) {
                REJECTED.incrementAndGet();
                exchange.getResponseHeaders().set("retry-after", "1");
                respond(exchange, 429, "{\"statusCode\":429,\"name\":\"rate_limit_exceeded\"}");
                return;
            }

            Thread.sleep(latency);
            boolean batch = exchange.getRequestURI().getPath().endsWith("/batch");
            int emails = batch ? body.split(REFERENCE, -1).length - 1 : 1;
            EMAILS.addAndGet(emails);
            respond(
                    exchange,
                    200,
                    batch
                            ? IntStream.range(0, emails)
                                    .mapToObj(index -> id())
                                    .collect(Collectors.joining(",", "{\"data\":[", "]}"))
                            : id());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private static String id() {
        return "{\"id\":\"" + UUID.randomUUID() + "\"}";
    }

    private static synchronized boolean withinLimit(int limit) {
        long second = System.currentTimeMillis() / 1000;

        if (second != window) {
            window = second;
            used = 0;
        }

        return used++ < limit;
    }

    private static void respond(HttpExchange exchange, int status, String json)
            throws IOException {
        byte[] response = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, response.length);
        exchange.getResponseBody().write(response);
    }

    private static void report() throws InterruptedException {
        while (true) {
            Thread.sleep(5_000);
            System.out.printf(
                    "%s requests=%d rejected=%d emails=%d%n",
                    Instant.now(), REQUESTS.get(), REJECTED.get(), EMAILS.get());
        }
    }
}
