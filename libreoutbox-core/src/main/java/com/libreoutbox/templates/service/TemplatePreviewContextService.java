// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.service;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.json.JsonLimits;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.templates.api.dto.TemplatePreviewContextResponse;
import com.libreoutbox.templates.api.dto.TemplateVariableResponse;
import com.libreoutbox.templates.api.dto.TemplateVariablesResponse;
import com.libreoutbox.templates.api.dto.UpdateTemplatePreviewContextRequest;
import com.libreoutbox.templates.entity.TemplatePreviewContext;
import com.libreoutbox.templates.repository.TemplatePreviewContextRepository;
import com.libreoutbox.templates.repository.TemplateRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The preview context of each template (a contact and sample data), shared by the workspace's
 * editors, and the variable paths a template can insert for it. Paths and types are derived from
 * the contact's attributes and the sample data; values are never returned.
 */
@Service
@RequiredArgsConstructor
public class TemplatePreviewContextService {
    /** Most variable paths returned; deeper or larger models are cut. */
    static final int MAX_VARIABLES = 500;

    private final TemplateRepository templates;
    private final TemplatePreviewContextRepository contexts;
    private final ContactService contacts;

    /** The stored context, or an empty one. */
    @Transactional(readOnly = true)
    public TemplatePreviewContextResponse get(UUID workspaceId, UUID templateId) {
        requireTemplate(workspaceId, templateId);

        return contexts.findByWorkspaceIdAndTemplateId(workspaceId, templateId)
                .map(context -> toResponse(workspaceId, context))
                .orElseGet(
                        () -> new TemplatePreviewContextResponse(templateId, null, Map.of(), null));
    }

    /**
     * Replaces the context.
     *
     * @throws ApiException {@code NOT_FOUND} for a template of another workspace, {@code
     *     VALIDATION_FAILED} for a contact that is not in the workspace or oversized data
     */
    @Transactional
    public TemplatePreviewContextResponse put(
            UUID workspaceId, UUID templateId, UpdateTemplatePreviewContextRequest request) {
        requireTemplate(workspaceId, templateId);
        Map<String, Object> data = request.data() == null ? Map.of() : request.data();
        String violation = JsonLimits.violation(data);

        if (violation != null) {
            throw ApiException.invalidField("data", "INVALID", violation);
        }

        if (request.contactId() != null
                && contacts.find(workspaceId, request.contactId()).isEmpty()) {
            throw ApiException.invalidField(
                    "contactId", "NOT_FOUND", "is not a contact of the workspace");
        }

        TemplatePreviewContext context =
                contexts.findByWorkspaceIdAndTemplateId(workspaceId, templateId)
                        .orElseGet(() -> new TemplatePreviewContext(workspaceId, templateId));
        context.change(request.contactId(), data);

        try {
            return toResponse(workspaceId, contexts.saveAndFlush(context));
        } catch (DataIntegrityViolationException exception) {
            throw ApiException.conflict("The preview context was changed concurrently.");
        }
    }

    /**
     * The variable paths of the template's model: {@code contact.*} of the given contact (or of the
     * context's contact, or the sample contact), {@code data.*} of the stored sample data, {@code
     * workspace.name} and {@code unsubscribeUrl}.
     *
     * @throws ApiException {@code NOT_FOUND} for a template of another workspace or an unknown
     *     contact
     */
    @Transactional(readOnly = true)
    public TemplateVariablesResponse variables(
            UUID workspaceId, UUID templateId, @Nullable UUID contactId) {
        requireTemplate(workspaceId, templateId);
        Optional<TemplatePreviewContext> context =
                contexts.findByWorkspaceIdAndTemplateId(workspaceId, templateId);
        UUID chosen =
                contactId != null
                        ? contactId
                        : context.map(TemplatePreviewContext::getContactId).orElse(null);
        Map<String, Object> model = new LinkedHashMap<>();
        model.put(TemplateVariables.CONTACT, contactModel(workspaceId, chosen, contactId != null));
        model.put(
                TemplateVariables.DATA,
                context.map(TemplatePreviewContext::getData).orElse(Map.of()));
        model.put(TemplateVariables.WORKSPACE, Map.of("name", ""));
        model.put(TemplateVariables.UNSUBSCRIBE_URL, "");
        List<TemplateVariableResponse> paths = new ArrayList<>();
        boolean complete = collect(model, "", paths);

        return new TemplateVariablesResponse(paths, !complete);
    }

    private Map<String, Object> contactModel(
            UUID workspaceId, @Nullable UUID contactId, boolean required) {
        Optional<ContactSnapshot> contact =
                contactId == null ? Optional.empty() : contacts.find(workspaceId, contactId);

        if (contact.isEmpty() && required) {
            throw ApiException.notFound("Contact");
        }

        return contact.map(contacts::variables).orElseGet(TemplatePreviewContextService::sample);
    }

    /** The fields every contact has, with placeholder values that only carry the types. */
    private static Map<String, Object> sample() {
        Map<String, Object> sample = new LinkedHashMap<>();
        sample.put("id", "");
        sample.put("email", "");
        sample.put("externalId", "");
        sample.put("subscribed", true);
        sample.put("status", "");
        sample.put("attributes", Map.of());

        return sample;
    }

    /** Adds the paths of the value; returns false when the maximum was reached. */
    private static boolean collect(Object value, String path, List<TemplateVariableResponse> out) {
        if (!path.isEmpty()) {
            if (out.size() >= MAX_VARIABLES) {
                return false;
            }

            out.add(new TemplateVariableResponse(path, type(value)));
        }

        if (value instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String child =
                        path.isEmpty() ? entry.getKey().toString() : path + "." + entry.getKey();

                if (!collect(entry.getValue(), child, out)) {
                    return false;
                }
            }
        }

        return true;
    }

    private static String type(@Nullable Object value) {
        return switch (value) {
            case null -> "null";
            case Map<?, ?> _ -> "object";
            case List<?> _ -> "array";
            case Boolean _ -> "boolean";
            case Number _ -> "number";
            default -> "string";
        };
    }

    private void requireTemplate(UUID workspaceId, UUID templateId) {
        if (templates.findByIdAndWorkspaceId(templateId, workspaceId).isEmpty()) {
            throw ApiException.notFound("Template");
        }
    }

    private TemplatePreviewContextResponse toResponse(
            UUID workspaceId, TemplatePreviewContext context) {
        UUID contactId =
                context.getContactId() != null
                                && contacts.find(workspaceId, context.getContactId()).isPresent()
                        ? context.getContactId()
                        : null;

        return new TemplatePreviewContextResponse(
                context.getTemplateId(), contactId, context.getData(), context.getUpdatedAt());
    }
}
