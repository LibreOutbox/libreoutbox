// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.validation;

import com.libreoutbox.audiences.model.AudienceSnapshot;
import com.libreoutbox.audiences.service.AudienceService;
import com.libreoutbox.sequences.model.DefinitionProblem;
import com.libreoutbox.sequences.model.SequenceDefinition;
import com.libreoutbox.sequences.model.StepDefinition;
import com.libreoutbox.sequences.model.StepType;
import com.libreoutbox.sequences.model.TriggerDefinition;
import com.libreoutbox.sequences.model.TriggerType;
import com.libreoutbox.templates.model.TemplateSummary;
import com.libreoutbox.templates.service.TemplateRenderingService;
import com.libreoutbox.webhooks.service.WebhookEndpointService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Checks that the templates (published), webhook endpoints and audience a definition refers to
 * exist in the workspace. Publishing requires it; saving a draft only reports warnings, because the
 * referenced resources may be created later.
 */
@Component
@RequiredArgsConstructor
public class SequenceReferences {
    private final TemplateRenderingService templates;
    private final WebhookEndpointService webhooks;
    private final AudienceService audiences;

    /** Problems of the references; tolerates definitions that are otherwise invalid. */
    public List<DefinitionProblem> check(UUID workspaceId, SequenceDefinition definition) {
        List<DefinitionProblem> problems = new ArrayList<>();

        if (definition == null) {
            return problems;
        }

        checkAudience(workspaceId, definition.trigger(), problems);

        if (definition.steps() != null) {
            definition.steps().forEach((key, step) -> checkStep(workspaceId, key, step, problems));
        }

        return problems;
    }

    private void checkStep(
            UUID workspaceId, String key, StepDefinition step, List<DefinitionProblem> problems) {
        if (step == null) {
            return;
        }

        if (step.type() == StepType.SEND_EMAIL && step.template() != null) {
            checkTemplate(workspaceId, "steps." + key + ".template", step.template(), problems);
        }

        if (step.type() == StepType.WEBHOOK
                && step.webhook() != null
                && webhooks.target(workspaceId, step.webhook()).isEmpty()) {
            problems.add(
                    new DefinitionProblem(
                            "steps." + key + ".webhook",
                            "webhook endpoint '" + step.webhook() + "' does not exist"));
        }
    }

    private void checkTemplate(
            UUID workspaceId, String path, String key, List<DefinitionProblem> problems) {
        Optional<TemplateSummary> template = templates.findByKey(workspaceId, key);

        if (template.isEmpty()) {
            problems.add(new DefinitionProblem(path, "template '" + key + "' does not exist"));
        } else if (template.get().publishedRevisionId() == null) {
            problems.add(new DefinitionProblem(path, "template '" + key + "' is not published"));
        }
    }

    private void checkAudience(
            UUID workspaceId, TriggerDefinition trigger, List<DefinitionProblem> problems) {
        if (trigger == null
                || trigger.type() != TriggerType.SCHEDULE
                || trigger.audienceId() == null) {
            return;
        }

        Optional<AudienceSnapshot> audience = audiences.find(workspaceId, trigger.audienceId());

        if (audience.isEmpty()) {
            problems.add(new DefinitionProblem("trigger.audienceId", "audience does not exist"));
        } else if (audience.get().archivedAt() != null) {
            problems.add(new DefinitionProblem("trigger.audienceId", "audience is archived"));
        }
    }
}
