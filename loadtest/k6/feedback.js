// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors
//
// Scenario 4: tracking and provider feedback bursts, replayed against messages that were really
// sent earlier:
//   - Brevo webhooks (POST /api/v1/provider-feedback/{token}) with delivered, opened and click
//     events for up to MESSAGES messages sent through the fake Brevo (run transactional.js or a
//     campaign with PROVIDER=brevo first); WEBHOOK_RATE requests/s, WEBHOOK_BATCH events each.
//   - Open and click tracking requests (GET /api/t/...) for URLs the SMTP sink captured from
//     marketing emails (run a campaign with PROVIDER=smtp first); TRACKING_RATE requests/s.
//
//   WEBHOOK_RATE=200 WEBHOOK_BATCH=10 TRACKING_RATE=500 DURATION=60s

import http from "k6/http";
import { check, fail } from "k6";
import { BASE, bootstrap, client } from "./lib/libreoutbox.js";

const MESSAGES = Number(__ENV.MESSAGES || 1000);
// setup() data is copied into every VU: keep it small (100k URLs x 1,000 VUs exhausted memory).
const TRACKING_URLS = Number(__ENV.TRACKING_URLS || 5000);
const BATCH = Number(__ENV.WEBHOOK_BATCH || 10);
const SINK = __ENV.SINK_URL || "http://smtp-sink:8025";

export const options = {
  setupTimeout: "300s",
  discardResponseBodies: true,
  scenarios: {
    webhooks: {
      executor: "constant-arrival-rate",
      exec: "webhook",
      rate: Number(__ENV.WEBHOOK_RATE || 100),
      timeUnit: "1s",
      duration: __ENV.DURATION || "60s",
      preAllocatedVUs: 20,
      maxVUs: 100,
    },
    tracking: {
      executor: "constant-arrival-rate",
      exec: "track",
      rate: Number(__ENV.TRACKING_RATE || 300),
      timeUnit: "1s",
      duration: __ENV.DURATION || "60s",
      preAllocatedVUs: 50,
      maxVUs: 300,
    },
  },
  summaryTrendStats: ["avg", "med", "p(90)", "p(95)", "p(99)", "max"],
};

// Reads the newest sent messages (run the Brevo send right before). Few pages only: every page of
// GET /api/v1/messages counts all matching messages (seconds on a table with a million rows).
function brevoMessageIds(api) {
  const ids = [];

  for (let page = 0; ids.length < MESSAGES && page < Math.ceil(MESSAGES / 100) + 2; page++) {
    const response = api.get(`/api/v1/messages?status=SENT&size=100&page=${page}`);
    const items = response.json().items;

    if (items.length === 0) {
      break;
    }

    items
      .filter((m) => m.providerMessageId && m.providerMessageId.includes("mailin"))
      .forEach((m) => ids.push(m.providerMessageId));
  }

  return ids.slice(0, MESSAGES);
}

export function setup() {
  const context = bootstrap();
  const api = client(context.apiKey);
  const feedback = api.post(`/api/v1/providers/${context.brevoProviderId}/feedback-url`, {});

  if (feedback.status !== 200) {
    fail(`feedback url: HTTP ${feedback.status} ${feedback.body}`);
  }

  // The URL is built from the public URL; call the API service directly.
  context.webhook = feedback.json().url.replace(/^https?:\/\/[^/]+/, BASE);
  context.messageIds = brevoMessageIds(api);
  context.tracking = http
    .get(`${SINK}/tracking?limit=${TRACKING_URLS}`, { responseType: "text" })
    .body.split("\n")
    .filter((url) => url.length > 0)
    .map((url) => url.replace(/^https?:\/\/[^/]+/, BASE));
  console.log(
    `feedback: ${context.messageIds.length} Brevo messages, ${context.tracking.length} tracking URLs`,
  );

  return context;
}

const KINDS = ["delivered", "opened", "click"];

export function webhook(context) {
  if (context.messageIds.length === 0) {
    return;
  }

  const now = Math.floor(Date.now() / 1000);
  const events = [];

  for (let index = 0; index < BATCH; index++) {
    const id = context.messageIds[Math.floor(Math.random() * context.messageIds.length)];
    const kind = KINDS[(__ITER + index) % KINDS.length];
    const event = { event: kind, email: "someone@loadtest.example", "message-id": id, ts_event: now };

    if (kind === "click") {
      event.link = "https://shop.example.com/new/1";
    }

    events.push(event);
  }

  const response = http.post(context.webhook, JSON.stringify(events), {
    headers: { "Content-Type": "application/json" },
    tags: { name: "webhook" },
  });
  check(response, { "webhook 2xx": (r) => r.status >= 200 && r.status < 300 });
}

export function track(context) {
  if (context.tracking.length === 0) {
    return;
  }

  const url = context.tracking[(__VU * 7919 + __ITER) % context.tracking.length];
  const response = http.get(url, { redirects: 0, tags: { name: url.includes("/t/o/") ? "open" : "click" } });
  check(response, { "tracking 2xx/3xx": (r) => r.status >= 200 && r.status < 400 });
}
