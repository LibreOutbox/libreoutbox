// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors
//
// Shared k6 helpers: idempotent bootstrap of a load-test workspace through the public API (first-run
// setup or sign-in, an API key, SMTP, Brevo and Resend providers, partials and published templates), and
// small request helpers. Everything goes through the API; nothing touches the database.

import http from "k6/http";
import { check, fail } from "k6";

export const BASE = __ENV.BASE_URL || "http://api:8080";
const OWNER = { email: "owner@loadtest.example", password: "load-test-password-1234" };
const SETUP_CODE = __ENV.SETUP_CODE || "loadtest-setup-code-0001";

export const SCOPES = [
  "providers:read", "providers:manage", "webhooks:manage", "contacts:read", "contacts:write",
  "templates:read", "templates:write", "templates:publish", "sequences:read", "sequences:write",
  "sequences:publish", "audiences:read", "audiences:write", "campaigns:read", "campaigns:write",
  "campaigns:launch", "messages:read", "messages:send", "events:read", "events:write", "stats:read",
];

function json(response, expected, what) {
  const ok = Array.isArray(expected) ? expected.includes(response.status) : response.status === expected;

  if (!ok) {
    fail(`${what}: HTTP ${response.status} ${response.body}`);
  }

  return response.body ? response.json() : null;
}

function xsrf() {
  const cookies = http.cookieJar().cookiesForURL(BASE);
  return cookies["XSRF-TOKEN"] ? cookies["XSRF-TOKEN"][0] : "";
}

function sessionPost(path, body, workspaceId) {
  const headers = { "Content-Type": "application/json", "X-XSRF-TOKEN": xsrf() };

  if (workspaceId) {
    headers["X-Workspace-Id"] = workspaceId;
  }

  return http.post(`${BASE}${path}`, JSON.stringify(body), { headers, responseType: "text" });
}

/** Signs in (completing first-run setup on a fresh database) and returns the workspace id. */
function signIn() {
  http.get(`${BASE}/api/v1/auth/csrf`);
  const status = json(
    http.get(`${BASE}/api/v1/setup/status`, { responseType: "text" }),
    200,
    "setup status",
  );
  let me;

  if (status.setupRequired) {
    me = json(
      sessionPost("/api/v1/setup", {
        email: OWNER.email,
        password: OWNER.password,
        displayName: "Load test",
        workspaceName: "Load test",
        setupCode: SETUP_CODE,
      }),
      201,
      "setup",
    );
  } else {
    me = json(sessionPost("/api/v1/auth/login", OWNER), 200, "login");
  }

  http.get(`${BASE}/api/v1/auth/csrf`);

  return me.workspaces[0].id;
}

/** API client bound to one API key. */
export function client(apiKey) {
  // Bodies are read even when a scenario discards them by default (the bootstrap needs them).
  const params = () => ({
    headers: { Authorization: `Bearer ${apiKey}`, "Content-Type": "application/json" },
    responseType: "text",
  });

  return {
    get: (path, tags) => http.get(`${BASE}${path}`, Object.assign(params(), { tags })),
    post: (path, body, tags) =>
      http.post(`${BASE}${path}`, JSON.stringify(body), Object.assign(params(), { tags })),
    patch: (path, body) => http.patch(`${BASE}${path}`, JSON.stringify(body), params()),
  };
}

function findByName(api, path, field, value) {
  const page = json(api.get(`${path}?size=100`), 200, `list ${path}`);
  return (page.items || page).find((item) => item[field] === value);
}

function ensureProvider(api, body) {
  const existing = findByName(api, "/api/v1/providers", "name", body.name);

  if (existing) {
    return existing.id;
  }

  return json(api.post("/api/v1/providers", body), 201, `provider ${body.name}`).id;
}

function ensurePartial(api, key, content) {
  if (findByName(api, "/api/v1/partials", "key", key)) {
    return;
  }

  json(api.post("/api/v1/partials", { key, name: key, content }), 201, `partial ${key}`);
}

function ensurePublishedTemplate(api, template) {
  let existing = findByName(api, "/api/v1/templates", "key", template.key);

  if (!existing) {
    existing = json(api.post("/api/v1/templates", template), 201, `template ${template.key}`);
  }

  if (!existing.publishedRevisionId) {
    json(api.post(`/api/v1/templates/${existing.id}/publish`, {}), [200, 201], "publish");
  }

  return existing.id;
}

/**
 * Prepares the workspace and returns {apiKey, workspaceId, smtpProviderId, brevoProviderId,
 * resendProviderId}. The provider used for sends is the workspace default: PROVIDER=smtp (default),
 * brevo or resend. The Resend provider keeps its default rate; RESEND_MODE=SINGLE (default) or BATCH.
 */
export function bootstrap() {
  const workspaceId = signIn();
  const created = json(
    sessionPost("/api/v1/api-keys", { name: `k6-${Date.now()}`, scopes: SCOPES }, workspaceId),
    201,
    "api key",
  );
  const api = client(created.secret);
  const smtpProviderId = ensureProvider(api, {
    name: "loadtest-smtp",
    type: "SMTP",
    fromEmail: "sender@loadtest.example",
    fromName: "Load test",
    maxSendsPerSecond: 100000,
    smtp: { host: "smtp-sink", port: 2525, security: "NONE" },
  });
  const brevoProviderId = ensureProvider(api, {
    name: "loadtest-brevo",
    type: "BREVO",
    fromEmail: "sender@loadtest.example",
    fromName: "Load test",
    maxSendsPerSecond: 100000,
    settings: { apiKey: "xkeysib-loadtest" },
  });
  const resendMode = (__ENV.RESEND_MODE || "SINGLE").toUpperCase();
  const resendProviderId = ensureProvider(api, {
    name: `loadtest-resend-${resendMode.toLowerCase()}`,
    type: "RESEND",
    fromEmail: "sender@loadtest.example",
    fromName: "Load test",
    settings: { apiKey: "re_loadtest", sendingMode: resendMode },
  });
  const provider = (__ENV.PROVIDER || "smtp").toLowerCase();
  const defaultId =
    { brevo: brevoProviderId, resend: resendProviderId }[provider] || smtpProviderId;
  json(api.post(`/api/v1/providers/${defaultId}/default`, {}), 200, "default provider");

  ensurePartial(api, "footer", FOOTER);
  ensurePartial(api, "layout", LAYOUT);
  ensurePartial(api, "footer-text", "Load test Ltd. Unsubscribe: {{unsubscribeUrl}}");
  ensurePublishedTemplate(api, ORDER_TEMPLATE);
  const marketingTemplateId = ensurePublishedTemplate(api, NEWSLETTER_TEMPLATE);

  return {
    apiKey: created.secret,
    workspaceId,
    smtpProviderId,
    brevoProviderId,
    resendProviderId,
    defaultProviderId: defaultId,
    marketingTemplateId,
  };
}

export function expectStatus(response, status, name) {
  return check(response, { [`${name} ${status}`]: (r) => r.status === status });
}

/** Data of the transactional order email (about 6 KB of HTML after rendering). */
export function orderData(index) {
  return {
    locale: index % 2 === 0 ? "en-US" : "de-DE",
    order: {
      number: 10000 + index,
      placedAt: "2026-11-27T09:30:00Z",
      currency: "EUR",
      total: 129.9,
      pickup: false,
      tracking: { url: `https://track.example.com/${index}` },
      shipping: { name: "Ada Lovelace", street: "Hauptstr. 1", zip: "10115", city: "Berlin" },
      lines: [
        { name: "Notebook", url: "https://shop.example.com/p/1", quantity: 2, price: 9.95, giftWrap: true },
        { name: "Fountain pen", url: "https://shop.example.com/p/2", quantity: 1, price: 89, giftWrap: false },
        { name: "Ink", url: "https://shop.example.com/p/3", quantity: 3, price: 7, giftWrap: false },
      ],
    },
  };
}

const LAYOUT = `<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width">
<title>{{title}}</title>
<style>body{margin:0;background:#f4f4f5;font-family:Arial,sans-serif}.card{background:#fff;max-width:600px;margin:0 auto;padding:32px}</style>
<!--[if mso]><style>table{border-collapse:collapse}</style><![endif]-->
</head><body>
<div class="card">
<img src="https://cdn.example.com/logo.png" width="120" alt="Load test shop">
{{> @partial-block}}
{{> footer}}
</div></body></html>`;

const FOOTER = `<hr style="border:none;border-top:1px solid #eee;margin:24px 0">
<p style="font-size:12px;color:#71717a">Load test Ltd., Hauptstr. 1, 10115 Berlin.
<a href="{{unsubscribeUrl}}">Unsubscribe</a> | <a href="mailto:help@loadtest.example">Help</a></p>`;

export const ORDER_TEMPLATE = {
  key: "lt-order-shipped",
  name: "Load test: order shipped",
  category: "TRANSACTIONAL",
  subject: "Your order #{{data.order.number}} has shipped, {{default contact.attributes.firstName \"there\"}}",
  preheader: "{{data.order.lines.length}} items are on their way to {{data.order.shipping.city}}",
  html: `{{#> layout title="Order shipped"}}
<h1 style="font-size:22px;margin:0 0 16px">Good news, {{default contact.attributes.firstName "there"}}!</h1>
<p>Your order <strong>#{{data.order.number}}</strong> from {{formatDate data.order.placedAt dateStyle="long" locale=data.locale}} is on its way.</p>
<table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="border-collapse:collapse">
  {{#each data.order.lines as |line|}}
  <tr>
    <td style="padding:8px 0;border-bottom:1px solid #eee"><a href="{{line.url}}">{{line.name}}</a>{{#if line.giftWrap}} (gift wrapped){{/if}}</td>
    <td style="padding:8px 0;border-bottom:1px solid #eee" align="right">{{line.quantity}} x {{formatNumber line.price style="currency" currency=@root.data.order.currency locale=@root.data.locale}}</td>
  </tr>
  {{/each}}
  <tr><td><strong>Total</strong></td><td align="right"><strong>{{formatNumber data.order.total style="currency" currency=data.order.currency locale=data.locale}}</strong></td></tr>
</table>
{{#if (and data.order.tracking (not data.order.pickup))}}
<p><a href="{{data.order.tracking.url}}">Track your parcel</a></p>
{{else}}
<p>We will email you when your parcel can be collected.</p>
{{/if}}
<p>Shipping to {{data.order.shipping.name}}, {{data.order.shipping.street}}, {{data.order.shipping.zip}} {{uppercase data.order.shipping.city}}.</p>
{{/layout}}`,
  text: `Good news, {{default contact.attributes.firstName "there"}}!

Your order #{{data.order.number}} is on its way.
{{#each data.order.lines}}
- {{quantity}} x {{name}}: {{formatNumber price style="currency" currency=@root.data.order.currency}}
{{/each}}
{{> footer-text}}`,
};

export const NEWSLETTER_TEMPLATE = {
  key: "lt-newsletter",
  name: "Load test: newsletter",
  category: "MARKETING",
  subject: "News for you, {{default contact.attributes.firstName \"friend\"}}",
  preheader: "Three things we shipped this month",
  html: `{{#> layout title="Newsletter"}}
<h1 style="font-size:22px;margin:0 0 16px">Hello {{default contact.attributes.firstName "friend"}},</h1>
<p>Here is what is new this month at {{workspace.name}}.</p>
<ul>
  <li><a href="https://shop.example.com/new/1">A faster checkout</a></li>
  <li><a href="https://shop.example.com/new/2">Gift cards</a></li>
  <li><a href="https://shop.example.com/new/3">Our winter collection</a></li>
</ul>
{{#if contact.attributes.plan}}<p>Your plan: {{contact.attributes.plan}}</p>{{/if}}
{{/layout}}`,
  text: `Hello {{default contact.attributes.firstName "friend"}}, here is what is new this month.
{{> footer-text}}`,
};
