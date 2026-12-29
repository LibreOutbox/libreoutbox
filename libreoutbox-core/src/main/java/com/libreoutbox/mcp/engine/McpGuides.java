// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.engine;

import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncResourceSpecification;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.List;

/**
 * Read-only MCP resources: short reference guides an assistant can read before using the tools
 * (audience predicates, template syntax with layouts and partials, sequences, the campaign launch
 * flow). They contain no workspace data, so they need no permission.
 */
public final class McpGuides {
    static final String MARKDOWN = "text/markdown";

    private static final String PREDICATES =
            """
            # Audience and condition predicates

            A predicate is JSON over contact variables. Combine with {"all": [...]}, {"any": [...]}
            and {"not": {...}}; compare with {"path": "contact.attributes.plan", "op": "eq",
            "value": "pro"}. Operators: exists, eq, ne, in, contains, startsWith, gt, gte, lt, lte.
            A value can reference another path: {"path": "..."}. {} matches every contact.

            Paths: contact.email, contact.subscribed, contact.attributes.<key>. Sequence conditions
            can also read event.name, event.data.<key> and run.data.<key>; conditions of EVENT
            triggers can read contact.* and event.*, but not run.*.

            Unsubscribed and suppressed contacts never receive marketing email, whatever the
            predicate says; estimate_audience shows how many are excluded.
            """;

    private static final String TEMPLATES =
            """
            # Templates

            Templates are Handlebars, validated and rendered by LibreOutbox's sandboxed renderer.
            Parts: subject, preheader and text are plain text; html is HTML (output is escaped).

            Variables: contact.email, contact.id, contact.externalId, contact.attributes.<key>,
            data.<key> (send or campaign data), workspace.name, unsubscribeUrl, campaign.name in
            campaigns and event.<key> in sequences.

            Syntax: {{contact.email}}, {{#if data.coupon}}...{{else}}...{{/if}},
            {{#unless x}}, {{#each data.items as |item|}}{{item.name}}{{/each}}, {{#with x}},
            {{@index}}, {{@root.x}}. Helpers: eq ne lt gt and or not default uppercase lowercase
            lookup, {{formatDate data.date dateStyle="long" locale="de-DE"}} and
            {{formatNumber data.total style="currency" currency="EUR"}}.

            Missing values: a plain {{variable}} that is missing fails the email
            (RENDER_MISSING_VARIABLE). For optional values use {{default contact.attributes.firstName
            "there"}} or {{#if ...}}; the objects before the last field must exist
            (contact.attributes always does).

            Not allowed: {{{triple}}} and {{& x}}, Mustache sections like {{#items}} (use #each or
            #with), inline partials, other helpers, output inside <script>, <style>, style="",
            on*="" or unquoted attributes. Links keep only https, http, mailto and tel.

            Partials and layouts are reusable pieces stored once per workspace (list_partials,
            get_partial, create_partial, update_partial). Reuse them instead of copying markup:
            - A partial is a snippet included with {{> key}}, for example {{> footer}}. It sees
              the template's variables and can take hash arguments:
              {{> button url=data.url label="Open"}} (inside: {{url}} and {{label}}).
            - A layout is a partial that frames a template's content: its content contains
              {{> @partial-block}} where the template's content goes. A template uses it as a
              block: {{#> base}}<p>Hi {{contact.attributes.firstName}}</p>{{/base}}. Put the
              shared <html>, header and footer (with {{unsubscribeUrl}} for marketing email) in
              the layout and only the message in the template.
            - Keys use letters, digits and _ . / - and cannot change; partial names must be
              static (no {{> (lookup ...)}}). Partials may use other partials, without cycles.
            Every partial save is a revision. Publishing a template pins the partial revisions it
            uses; after a partial changes, publish the templates that use it again (usedBy in
            get_partial lists them).

            Workflow for a new email: list_partials to find a layout and partials, create
            missing ones, create_template with the layout block, preview_template,
            send_template_test to the user if wanted, then publish_template after the user agrees.

            MARKETING templates must use {{unsubscribeUrl}} (directly or in a partial). Saving
            reports problems with field, code, line, column and partial. Preview with
            preview_template before sending; get_template_preview_context has the sample data the
            workspace previews with. Only published templates can be sent. A
            SERVICE_UNAVAILABLE error with retryable=true means the renderer is temporarily down:
            retry later with the same arguments.
            """;

    private static final String CAMPAIGNS =
            """
            # Launching a campaign

            1. create_campaign with a published MARKETING template and an audience.
            2. estimate_audience and send_campaign_test to yourself or the user.
            3. prepare_campaign_launch: returns a summary and a one-time confirmationToken; nothing
               is sent.
            4. Show the summary (template, audience, eligible recipients, start time) to the user.
            5. Only after the user's explicit approval, confirm_campaign_launch with the token.
               Tokens expire, belong to the client that prepared them and become invalid when
               the campaign changes.
            Use pause_campaign or cancel_campaign to stop a sending campaign.
            """;

    private static final String SEQUENCES =
            """
            # Sequences

            A sequence is an automation: its trigger starts a run for one contact, and the run
            walks a graph of steps. Build it as a draft (create_sequence, update_sequence), check
            it with validate_sequence, and activate it with publish_sequence only after the
            user approved the trigger and steps; runs then send real email.

            Definition: {"trigger": {...}, "reentry": "ONCE", "maxLifetime": "P30D",
            "start": "welcome", "steps": {"welcome": {...}, ...}}.
            - trigger: {"type": "EVENT", "event": "user.signed_up"} (track_event records events),
              {"type": "MANUAL"} (start_sequence), or {"type": "SCHEDULE", "cron":
              "0 0 9 * * MON", "timezone": "Europe/Berlin", "audienceId": "..."} (six cron
              fields: second minute hour day month weekday; without audienceId every eligible
              contact). An EVENT trigger takes an optional "condition" (a predicate, see
              libreoutbox://guides/predicates, over contact.* and event.*): the event starts a
              run only when it matches, and a filtered event does not count for reentry. It is
              checked once, not again during the run. For a sequence that sends only marketing
              email, use {"path": "contact.subscribed", "op": "eq", "value": true}.
            - reentry: ONCE (default), AFTER_COMPLETION or CONCURRENT.
            - steps: at most 100, keyed by lowercase keys ([a-z0-9][a-z0-9_-]*). Each step has a
              type and the fields of its type; branch fields name the next step's key, and a
              missing branch ends the run:
              SEND_EMAIL {template (key of a published template), next, failed, suppressed}
              DELAY {duration (ISO-8601, such as P2D or PT6H), next}
              WAIT_FOR_EVENT {event, timeout, received, timedOut}
              CONDITION {condition (a predicate, see libreoutbox://guides/predicates, over
                contact.*, event.* and run.*), yes, no}
              WEBHOOK {webhook (key of a webhook endpoint), method (POST, PUT or PATCH), next,
                failed}
              UPDATE_CONTACT {attributes and/or subscribed, next}
              EXIT {reason}
            - Every step must be reachable from start, and every loop must pass through a DELAY
              or WAIT_FOR_EVENT step. Waits and maxLifetime are at most a year and two years.
            - WAIT_FOR_EVENT also uses a matching event stored before the wait started, if the
              run has not used it yet and it was stored since the step before the wait began: the
              previous non-wait step, the previous wait's resolution, or the trigger event (the
              run's start) for a wait right after the trigger. The trigger event itself and events
              used by earlier waits never count.

            Example: welcome email, wait two days, then a tip unless the user upgraded:
            {"trigger": {"type": "EVENT", "event": "user.signed_up"}, "start": "welcome",
             "steps": {
              "welcome": {"type": "SEND_EMAIL", "template": "welcome", "next": "wait"},
              "wait": {"type": "DELAY", "duration": "P2D", "next": "upgraded"},
              "upgraded": {"type": "CONDITION", "condition": {"path":
                "contact.attributes.plan", "op": "eq", "value": "pro"}, "no": "tip"},
              "tip": {"type": "SEND_EMAIL", "template": "tip"}}}

            validate_sequence returns errors (path and message) and warnings for templates,
            webhook endpoints or audiences that do not exist yet; publishing needs them all.
            Changing a published sequence: update_sequence edits the draft, publish_sequence
            makes it the new version for new runs. pause_sequence stops new runs;
            delete_sequence archives it and cancels open runs. Inspect runs with
            list_sequence_runs, get_sequence_run and get_sequence_stats.
            """;

    private McpGuides() {}

    public static List<SyncResourceSpecification> specifications() {
        return List.of(
                guide(
                        "libreoutbox://guides/predicates",
                        "predicates",
                        "Audience predicates",
                        PREDICATES),
                guide(
                        "libreoutbox://guides/templates",
                        "templates",
                        "Templates: Handlebars syntax, variables and partials",
                        TEMPLATES),
                guide(
                        "libreoutbox://guides/sequences",
                        "sequences",
                        "Sequences: triggers, steps and publishing",
                        SEQUENCES),
                guide(
                        "libreoutbox://guides/campaign-launch",
                        "campaign-launch",
                        "Launching a campaign",
                        CAMPAIGNS));
    }

    private static SyncResourceSpecification guide(
            String uri, String name, String title, String text) {
        McpSchema.Resource resource =
                McpSchema.Resource.builder(uri, name).title(title).mimeType(MARKDOWN).build();

        return new SyncResourceSpecification(
                resource,
                (context, request) ->
                        McpSchema.ReadResourceResult.builder(
                                        List.of(
                                                McpSchema.TextResourceContents.builder(uri, text)
                                                        .mimeType(MARKDOWN)
                                                        .build()))
                                .build());
    }
}
