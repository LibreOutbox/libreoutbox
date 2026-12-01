// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.messaging.model.MessageEventType;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.MimeMessage;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CampaignTestSendIntegrationTest extends CampaignTestBase {
    private static final String LINKED_HTML =
            "<p>Hi {{default contact.attributes.firstName \"\"}}</p>"
                    + "<p><a href=\"https://example.com/offer?id=7\">Offer</a>"
                    + " <a href=\"{{unsubscribeUrl}}\">Unsubscribe</a></p>";

    @Test
    void given_testToContact_when_delivered_then_copyIsUntrackedWithPlaceholderUnsubscribe()
            throws Exception {
        // GIVEN
        Fixture fixture = linkedFixture();
        contact(fixture.owner(), "ada@example.com", true);
        UUID id = campaign(fixture);
        String messageId = testOne(fixture.owner(), id, "ada@example.com");

        // WHEN
        deliverAll();

        // THEN
        MimeMessage email = receivedBy("ada@example.com");
        String html = html(email);
        assertThat(html)
                .contains("href=\"https://example.com/offer?id=7\"")
                .contains("/api/u/preview")
                .doesNotContain("/api/t/");
        assertThat(email.getHeader("List-Unsubscribe")).isNull();
        mvc.perform(fixture.owner().get("/api/v1/messages/{id}", messageId))
                .andExpect(jsonPath("$.origin").value("TEST"))
                .andExpect(jsonPath("$.status").value("SENT"));
    }

    @Test
    void given_deliveredTestCopy_when_providerReportsOpenAndClick_then_nothingIsRecordedOrCounted()
            throws Exception {
        // GIVEN
        Fixture fixture = linkedFixture();
        Api.Session owner = fixture.owner();
        contact(owner, "ada@example.com", true);
        UUID id = campaign(fixture);
        UUID messageId = UUID.fromString(testOne(owner, id, "ada@example.com"));
        deliverAll();

        // WHEN
        recordEvent(messageId, MessageEventType.OPENED, false);
        recordEvent(messageId, MessageEventType.CLICKED, false);

        // THEN
        mvc.perform(owner.get("/api/v1/messages/{id}", messageId))
                .andExpect(jsonPath("$.firstOpenedAt").doesNotExist())
                .andExpect(jsonPath("$.firstClickedAt").doesNotExist())
                .andExpect(jsonPath("$.events.length()").value(2))
                .andExpect(jsonPath("$.events[0].type").value("QUEUED"))
                .andExpect(jsonPath("$.events[1].type").value("SENT"));
        mvc.perform(owner.get("/api/v1/events?name=email.opened"))
                .andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(owner.get("/api/v1/events?name=email.clicked"))
                .andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(owner.get("/api/v1/stats/overview?days=7"))
                .andExpect(jsonPath("$.totals.opened").value(0))
                .andExpect(jsonPath("$.totals.clicked").value(0));
        Map<String, Object> report = report(owner, id);
        assertThat(number(report, "opened")).isZero();
        assertThat(number(report, "clicked")).isZero();
    }

    private Fixture linkedFixture() throws Exception {
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        String templateId = publishedTemplate(owner, "linked", "MARKETING", "News", LINKED_HTML);
        UUID audienceId = audience(owner, "everyone", EVERYONE);

        return new Fixture(owner, templateId, audienceId);
    }

    @SuppressWarnings("unchecked")
    private String testOne(Api.Session owner, UUID campaignId, String email) throws Exception {
        Map<String, Object> body =
                Bodies.read(
                        mvc.perform(
                                        owner.post("/api/v1/campaigns/{id}/test", campaignId)
                                                .content(Bodies.json("emails", List.of(email))))
                                .andExpect(status().isOk()));

        return (String)
                ((List<Map<String, Object>>) body.get("results")).getFirst().get("messageId");
    }

    private static MimeMessage receivedBy(String email) {
        return Arrays.stream(SMTP.getReceivedMessages())
                .filter(message -> recipient(message).equals(email))
                .findFirst()
                .orElseThrow();
    }

    private static String recipient(MimeMessage message) {
        try {
            return message.getAllRecipients()[0].toString();
        } catch (MessagingException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String html(Part part) throws Exception {
        if (part.isMimeType("text/html")) {
            return (String) part.getContent();
        }

        if (part.getContent() instanceof Multipart multipart) {
            for (int index = 0; index < multipart.getCount(); index++) {
                String html = html(multipart.getBodyPart(index));

                if (html != null) {
                    return html;
                }
            }
        }

        return null;
    }
}
