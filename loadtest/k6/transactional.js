// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors
//
// Scenario 1: transactional burst. POST /api/v1/messages at a constant arrival rate, each with its
// own idempotency key (a small share is retried with the same key and body to exercise idempotent
// replays). Recipients cycle through RECIPIENTS addresses, so contacts are created on first use.
//
//   RATE=1000 DURATION=60s RECIPIENTS=20000 PROVIDER=smtp|brevo|resend

import { bootstrap, client, expectStatus, orderData } from "./lib/libreoutbox.js";

const RATE = Number(__ENV.RATE || 500);
const RECIPIENTS = Number(__ENV.RECIPIENTS || 20000);
const RUN = __ENV.RUN_ID || `${Date.now()}`;

export const options = {
  setupTimeout: "120s",
  discardResponseBodies: true,
  scenarios: {
    burst: {
      executor: "constant-arrival-rate",
      rate: RATE,
      timeUnit: "1s",
      duration: __ENV.DURATION || "60s",
      preAllocatedVUs: Number(__ENV.VUS || Math.max(50, RATE / 5)),
      maxVUs: Number(__ENV.MAX_VUS || Math.max(200, RATE)),
    },
  },
  thresholds: {
    "http_req_failed{name:send}": ["rate<0.01"],
    "http_req_duration{name:send}": ["p(95)<500"],
  },
  summaryTrendStats: ["avg", "med", "p(90)", "p(95)", "p(99)", "max"],
};

export function setup() {
  return bootstrap();
}

export default function (context) {
  const api = client(context.apiKey);
  // Every 50th request replays the VU's previous request (same key, same body).
  const retry = __ITER % 50 === 49;
  const iteration = retry ? __ITER - 1 : __ITER;
  const key = `${RUN}-${__VU}-${iteration}`;
  const recipient = (__VU * 7919 + iteration) % RECIPIENTS;
  const response = api.post(
    "/api/v1/messages",
    {
      template: "lt-order-shipped",
      to: { email: `user${recipient}@loadtest.example` },
      data: orderData(recipient),
      idempotencyKey: key,
    },
    { name: "send" },
  );
  expectStatus(response, 202, "send");
}
