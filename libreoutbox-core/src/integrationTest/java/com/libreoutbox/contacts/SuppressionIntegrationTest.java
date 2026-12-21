// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts;

import static com.libreoutbox.support.Bodies.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.contacts.service.SuppressionService;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import com.libreoutbox.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

class SuppressionIntegrationTest extends IntegrationTest {
    @Autowired private SuppressionService suppressions;
    @Autowired private ContactService contacts;

    @Test
    void given_contact_when_suppressHardBounce_then_listedAndContactBounced() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID ada = createContact(owner, "ada@example.com");

        // WHEN
        ResultActions created =
                mvc.perform(
                        owner.post("/api/v1/suppressions")
                                .content(
                                        json("email", "ADA@example.com", "reason", "HARD_BOUNCE")));

        // THEN
        created.andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("ada@example.com"))
                .andExpect(jsonPath("$.reason").value("HARD_BOUNCE"));
        mvc.perform(owner.get("/api/v1/contacts/{id}", ada))
                .andExpect(jsonPath("$.status").value("BOUNCED"));
        mvc.perform(owner.get("/api/v1/suppressions?q=ada"))
                .andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(owner.get("/api/v1/suppressions?q=bob"))
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void given_complaint_when_suppress_then_contactComplainedAndUnsubscribed() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID ada = createContact(owner, "ada@example.com");

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/suppressions")
                                .content(json("email", "ada@example.com", "reason", "COMPLAINT")));

        // THEN
        result.andExpect(status().isCreated());
        mvc.perform(owner.get("/api/v1/contacts/{id}", ada))
                .andExpect(jsonPath("$.status").value("COMPLAINED"))
                .andExpect(jsonPath("$.subscribed").value(false));
        mvc.perform(owner.get("/api/v1/events?name=contact.unsubscribed"))
                .andExpect(jsonPath("$.items[0].data.source").value("COMPLAINT"))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void given_suppression_when_delete_then_removedAndContactReactivated() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID ada = createContact(owner, "ada@example.com");
        UUID suppression =
                Bodies.id(
                        mvc.perform(
                                owner.post("/api/v1/suppressions")
                                        .content(
                                                json(
                                                        "email",
                                                        "ada@example.com",
                                                        "reason",
                                                        "HARD_BOUNCE"))));

        // WHEN
        ResultActions result = mvc.perform(owner.delete("/api/v1/suppressions/{id}", suppression));

        // THEN
        result.andExpect(status().isNoContent());
        mvc.perform(owner.get("/api/v1/contacts/{id}", ada))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        mvc.perform(owner.get("/api/v1/suppressions"))
                .andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(owner.get("/api/v1/audit-events"))
                .andExpect(jsonPath("$.items[*].action").value(hasItem("suppression.deleted")));
    }

    @Test
    void given_suppressedAddress_when_createContact_then_contactStartsBounced() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        mvc.perform(
                owner.post("/api/v1/suppressions")
                        .content(json("email", "ada@example.com", "reason", "HARD_BOUNCE")));

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/contacts").content(json("email", "ada@example.com")));

        // THEN
        result.andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("BOUNCED"));
    }

    @Test
    void given_softBounces_when_thresholdReached_then_suppressed() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID ada = createContact(owner, "ada@example.com");

        // WHEN
        for (int bounce = 0; bounce < 4; bounce++) {
            suppressions.recordSoftBounce(owner.workspaceId(), "ada@example.com");
        }
        boolean beforeThreshold = suppressions.isSuppressed(owner.workspaceId(), "ada@example.com");
        suppressions.recordSoftBounce(owner.workspaceId(), "ada@example.com");

        // THEN
        assertThat(beforeThreshold).isFalse();
        assertThat(suppressions.isSuppressed(owner.workspaceId(), "Ada@example.com")).isTrue();
        mvc.perform(owner.get("/api/v1/suppressions"))
                .andExpect(jsonPath("$.items[0].reason").value("SOFT_BOUNCE"))
                .andExpect(jsonPath("$.items[0].softBounceCount").value(5));
        mvc.perform(owner.get("/api/v1/contacts/{id}", ada))
                .andExpect(jsonPath("$.status").value("BOUNCED"));
    }

    @Test
    void given_markBouncedAndComplained_when_called_then_contactStatusesFollow() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID ada = createContact(owner, "ada@example.com");
        UUID bob = createContact(owner, "bob@example.com");

        // WHEN
        contacts.markBounced(owner.workspaceId(), "ada@example.com");
        contacts.markComplained(owner.workspaceId(), "bob@example.com");
        contacts.markBounced(owner.workspaceId(), "bob@example.com");

        // THEN
        mvc.perform(owner.get("/api/v1/contacts/{id}", ada))
                .andExpect(jsonPath("$.status").value("BOUNCED"));
        mvc.perform(owner.get("/api/v1/contacts/{id}", bob))
                .andExpect(jsonPath("$.status").value("COMPLAINED"));
    }

    @Test
    void given_invalidReason_when_create_then_validationFailed() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        ResultActions badReason =
                mvc.perform(
                        owner.post("/api/v1/suppressions")
                                .content(json("email", "ada@example.com", "reason", "NOPE")));
        ResultActions badEmail =
                mvc.perform(
                        owner.post("/api/v1/suppressions")
                                .content(json("email", "nope", "reason", "MANUAL")));

        // THEN
        badReason.andExpect(status().isBadRequest());
        badEmail.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("email"));
    }

    @Test
    void given_otherWorkspace_when_accessingSuppression_then_notFound() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID suppression =
                Bodies.id(
                        mvc.perform(
                                owner.post("/api/v1/suppressions")
                                        .content(
                                                json(
                                                        "email",
                                                        "ada@example.com",
                                                        "reason",
                                                        "MANUAL"))));
        Api.Session other =
                owner.inWorkspace(
                        Bodies.id(
                                mvc.perform(
                                        owner.post("/api/v1/workspaces")
                                                .content(json("name", "Other")))));

        // WHEN
        ResultActions delete = mvc.perform(other.delete("/api/v1/suppressions/{id}", suppression));
        ResultActions list = mvc.perform(other.get("/api/v1/suppressions"));

        // THEN
        delete.andExpect(status().isNotFound());
        list.andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(owner.get("/api/v1/suppressions"))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void given_viewerAndScopedKey_when_writingSuppressions_then_forbidden() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Api.Session viewer = people.join(owner, "viewer@example.com", "VIEWER");
        String key = api.apiKey(owner, "contacts:read");

        // WHEN
        ResultActions viewerPost =
                mvc.perform(
                        viewer.post("/api/v1/suppressions")
                                .content(json("email", "ada@example.com", "reason", "MANUAL")));
        ResultActions keyPost =
                mvc.perform(
                        Api.keyPost(key, "/api/v1/suppressions")
                                .content(json("email", "ada@example.com", "reason", "MANUAL")));
        ResultActions viewerList = mvc.perform(viewer.get("/api/v1/suppressions"));

        // THEN
        viewerPost.andExpect(status().isForbidden());
        keyPost.andExpect(status().isForbidden());
        viewerList.andExpect(status().isOk());
    }

    /** Creates a contact that agreed to marketing email. */
    private UUID createContact(Api.Session session, String email) throws Exception {
        return Bodies.id(
                mvc.perform(
                                session.post("/api/v1/contacts")
                                        .content(json("email", email, "subscribed", true)))
                        .andExpect(status().isCreated()));
    }
}
