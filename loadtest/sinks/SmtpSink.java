// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

import com.sun.net.httpserver.HttpServer;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Load-test SMTP sink: accepts every message as fast as possible and discards it. Speaks just
 * enough ESMTP for Jakarta Mail (EHLO, MAIL, RCPT, DATA, RSET, NOOP, QUIT; no TLS, no AUTH) and
 * prints the accepted message count and rate every 10 seconds. Run with {@code java SmtpSink.java}
 * on a JDK image; one virtual thread per connection.
 *
 * <p>With {@code CAPTURE_TRACKING=true} it also keeps the last 20,000 open-tracking and
 * click-tracking URLs found in message bodies (quoted-printable decoded) and serves them on {@code
 * GET http://smtp-sink:8025/tracking?limit=N} (one per line, removed when served), so the tracking
 * scenario can replay real opens and clicks.
 */
public final class SmtpSink {
    private static final AtomicLong MESSAGES = new AtomicLong();
    private static final byte[] CRLF = {'\r', '\n'};
    private static final boolean CAPTURE =
            Boolean.parseBoolean(System.getenv().getOrDefault("CAPTURE_TRACKING", "false"));
    private static final Pattern TRACKING = Pattern.compile("https?://[^\"'\\s<>]+/api/t/[oc]/[^\"'\\s<>]+");
    private static final ConcurrentLinkedDeque<String> URLS = new ConcurrentLinkedDeque<>();
    private static final AtomicLong CAPTURED = new AtomicLong();

    private SmtpSink() {}

    public static void main(String[] args) throws IOException {
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "2525"));
        Thread.ofPlatform().daemon(true).start(SmtpSink::report);

        if (CAPTURE) {
            serveTracking();
        }

        try (ServerSocket server = new ServerSocket(port, 512);
                var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            System.out.println("SMTP sink listening on " + port);

            while (true) {
                Socket socket = server.accept();
                executor.execute(() -> serve(socket));
            }
        }
    }

    private static void serve(Socket socket) {
        try (socket;
                InputStream in = new BufferedInputStream(socket.getInputStream(), 65536);
                OutputStream out = socket.getOutputStream()) {
            socket.setTcpNoDelay(true);
            reply(out, "220 sink ESMTP");
            String line;

            while ((line = readLine(in)) != null) {
                String command = line.length() >= 4 ? line.substring(0, 4).toUpperCase() : line;

                switch (command) {
                    case "EHLO" -> reply(out, "250-sink\r\n250-8BITMIME\r\n250 SIZE 52428800");
                    case "HELO", "MAIL", "RCPT", "RSET", "NOOP" -> reply(out, "250 OK");
                    case "DATA" -> {
                        reply(out, "354 End data with <CR><LF>.<CR><LF>");
                        skipData(in);
                        MESSAGES.incrementAndGet();
                        reply(out, "250 OK queued");
                    }
                    case "QUIT" -> {
                        reply(out, "221 Bye");
                        return;
                    }
                    default -> reply(out, "502 Command not implemented");
                }
            }
        } catch (IOException exception) {
            // The client went away; nothing to clean up.
        }
    }

    private static void skipData(InputStream in) throws IOException {
        StringBuilder body = CAPTURE ? new StringBuilder(8192) : null;
        String line;

        while ((line = readLine(in)) != null) {
            if (line.equals(".")) {
                break;
            }

            if (body != null) {
                // Quoted-printable soft line breaks end with "=".
                body.append(line.endsWith("=") ? line.substring(0, line.length() - 1) : line + "\n");
            }
        }

        if (body != null) {
            capture(body.toString().replace("=3D", "="));
        }
    }

    private static void capture(String body) {
        Matcher matcher = TRACKING.matcher(body);

        while (matcher.find()) {
            URLS.addLast(matcher.group());

            if (CAPTURED.incrementAndGet() > 20_000) {
                URLS.pollFirst();
                CAPTURED.decrementAndGet();
            }
        }
    }

    private static void serveTracking() throws IOException {
        HttpServer http = HttpServer.create(new InetSocketAddress(8025), 64);
        http.createContext(
                "/tracking",
                exchange -> {
                    String query = exchange.getRequestURI().getQuery();
                    int limit = query != null && query.startsWith("limit=")
                            ? Integer.parseInt(query.substring(6))
                            : 1000;
                    StringBuilder out = new StringBuilder();

                    for (int index = 0; index < limit; index++) {
                        String url = URLS.pollFirst();

                        if (url == null) {
                            break;
                        }

                        CAPTURED.decrementAndGet();
                        out.append(url).append('\n');
                    }

                    byte[] bytes = out.toString().getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(200, bytes.length);
                    exchange.getResponseBody().write(bytes);
                    exchange.close();
                });
        http.start();
    }

    private static String readLine(InputStream in) throws IOException {
        StringBuilder line = new StringBuilder(128);
        int value;

        while ((value = in.read()) != -1) {
            if (value == '\n') {
                int length = line.length();

                if (length > 0 && line.charAt(length - 1) == '\r') {
                    line.setLength(length - 1);
                }

                return line.toString();
            }

            if (line.length() < 16384) {
                line.append((char) value);
            }
        }

        return null;
    }

    private static void reply(OutputStream out, String text) throws IOException {
        out.write(text.getBytes(StandardCharsets.US_ASCII));
        out.write(CRLF);
        out.flush();
    }

    private static void report() {
        long previous = 0;

        while (true) {
            try {
                Thread.sleep(10_000);
            } catch (InterruptedException exception) {
                return;
            }

            long current = MESSAGES.get();
            System.out.printf(
                    "%s messages=%d rate=%.1f/s%n",
                    java.time.Instant.now(), current, (current - previous) / 10.0);
            previous = current;
        }
    }
}
