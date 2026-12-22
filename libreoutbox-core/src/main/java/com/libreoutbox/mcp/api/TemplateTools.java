// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.api;

import com.libreoutbox.common.api.Pagination;
import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.common.validation.BoundedJson;
import com.libreoutbox.mcp.api.dto.DeletedResponse;
import com.libreoutbox.mcp.engine.McpToolParams;
import com.libreoutbox.mcp.engine.McpToolSet;
import com.libreoutbox.templates.api.dto.CreateTemplateRequest;
import com.libreoutbox.templates.api.dto.PreviewTemplateRequest;
import com.libreoutbox.templates.api.dto.TemplatePreviewContextResponse;
import com.libreoutbox.templates.api.dto.TemplatePreviewResponse;
import com.libreoutbox.templates.api.dto.TemplateResponse;
import com.libreoutbox.templates.api.dto.TemplateRevisionResponse;
import com.libreoutbox.templates.api.dto.TemplateRevisionSummaryResponse;
import com.libreoutbox.templates.api.dto.TemplateTestResponse;
import com.libreoutbox.templates.api.dto.TemplateVariablesResponse;
import com.libreoutbox.templates.api.dto.TestTemplateRequest;
import com.libreoutbox.templates.api.dto.UpdateTemplatePreviewContextRequest;
import com.libreoutbox.templates.api.dto.UpdateTemplateRequest;
import com.libreoutbox.templates.model.TemplateCategory;
import com.libreoutbox.templates.service.TemplatePreviewContextService;
import com.libreoutbox.templates.service.TemplatePreviewService;
import com.libreoutbox.templates.service.TemplateService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * MCP tools for email templates (Handlebars, rendered by the renderer service); their partials and
 * layouts are in {@link PartialTools}. Calls that need the renderer fail with a retryable {@code
 * SERVICE_UNAVAILABLE} while it is down.
 */
@Component
@Validated
@RequiredArgsConstructor
public class TemplateTools implements McpToolSet {
    private final TemplateService templates;
    private final TemplatePreviewService previews;
    private final TemplatePreviewContextService contexts;

    @McpTool(
            name = "list_templates",
            title = "List templates",
            description =
                    "List templates (key, name, category TRANSACTIONAL or MARKETING, published"
                            + " revision), newest first, optionally by category or a key prefix."
                            + " Only published templates can be sent.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('templates:read')")
    public PageResponse<TemplateResponse> listTemplates(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Only this category", required = false)
                    TemplateCategory category,
            @McpToolParam(description = "A key prefix or an exact template id", required = false)
                    @Size(max = SearchTerm.MAX_LENGTH)
                    String search,
            @McpToolParam(description = McpToolParams.PAGE, required = false) @Min(0) Integer page,
            @McpToolParam(description = McpToolParams.SIZE, required = false) @Min(1) @Max(100)
                    Integer size) {
        return templates.list(workspaceId, category, search, Pagination.newestFirst(page, size));
    }

    @McpTool(
            name = "get_template",
            title = "Get template",
            description =
                    "Get a template with its draft content, publication state, the data paths it"
                            + " reads (variables) and the partials it uses.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('templates:read')")
    public TemplateResponse getTemplate(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Template id") @NotNull UUID templateId) {
        return templates.get(workspaceId, templateId);
    }

    @McpTool(
            name = "preview_template",
            title = "Preview template",
            description =
                    "Render the template's draft without sending, for an existing contact or a"
                            + " sample contact, with optional data. Use it before sending. A"
                            + " missing plain {{variable}} fails with RENDER_MISSING_VARIABLE;"
                            + " pass the data or use {{default x \"\"}} in the template.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('templates:read')")
    public TemplatePreviewResponse previewTemplate(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Template id") @NotNull UUID templateId,
            @McpToolParam(
                            description =
                                    "An existing contact to render for; needs the contacts:read"
                                            + " permission",
                            required = false)
                    UUID contactId,
            @McpToolParam(
                            description = "Sample contact fields instead of contactId",
                            required = false)
                    @BoundedJson
                    Map<String, Object> contact,
            @McpToolParam(description = "The {{data.*}} variables", required = false) @BoundedJson
                    Map<String, Object> data) {
        return previews.preview(
                workspaceId, templateId, new PreviewTemplateRequest(data, contact, contactId));
    }

    @McpTool(
            name = "get_template_preview_context",
            title = "Get template preview context",
            description =
                    "Get the contact and sample data the workspace's editors preview a template"
                            + " with; empty when none was saved. preview_template does not use them"
                            + " by itself: pass them to it.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('templates:read')")
    public TemplatePreviewContextResponse getTemplatePreviewContext(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Template id") @NotNull UUID templateId) {
        return contexts.get(workspaceId, templateId);
    }

    @McpTool(
            name = "set_template_preview_context",
            title = "Set template preview context",
            description =
                    "Replace the contact and sample data the workspace's editors preview a template"
                            + " with. Shared by the workspace and only used for previews. Whatever"
                            + " is omitted is cleared, so read the current one first.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('templates:write')")
    public TemplatePreviewContextResponse setTemplatePreviewContext(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Template id") @NotNull UUID templateId,
            @McpToolParam(
                            description = "A contact to preview with; omit for the sample contact",
                            required = false)
                    UUID contactId,
            @McpToolParam(description = "Sample {{data.*}} variables", required = false)
                    @BoundedJson
                    Map<String, Object> data) {
        return contexts.put(
                workspaceId, templateId, new UpdateTemplatePreviewContextRequest(contactId, data));
    }

    @McpTool(
            name = "get_template_variables",
            title = "Get template variables",
            description =
                    "Get the variable paths and types a template can use (never values): the"
                            + " contact's fields and attributes, the saved sample data,"
                            + " workspace.name and unsubscribeUrl. get_template shows the ones it"
                            + " already reads.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('templates:read')")
    public TemplateVariablesResponse getTemplateVariables(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Template id") @NotNull UUID templateId,
            @McpToolParam(
                            description =
                                    "Contact whose attributes to list; default: the preview"
                                            + " context's contact",
                            required = false)
                    UUID contactId) {
        return contexts.variables(workspaceId, templateId, contactId);
    }

    @McpTool(
            name = "create_template",
            title = "Create template",
            description =
                    "Create a Handlebars template draft (read libreoutbox://guides/templates"
                            + " first). Reuse the workspace's layouts and partials (list_partials):"
                            + " wrap the html in a layout with {{#> layoutKey}}...{{/layoutKey}}"
                            + " and insert a partial with {{> partialKey}}. The renderer validates"
                            + " it; problems come back as field errors with code, line, column and"
                            + " partial. MARKETING templates must use {{unsubscribeUrl}} (directly"
                            + " or in a partial). Publish it to send it.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = false,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('templates:write')")
    public TemplateResponse createTemplate(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Key, name, category, subject, preheader, html, text")
                    @Valid
                    @NotNull
                    CreateTemplateRequest template) {
        return templates.create(workspaceId, template);
    }

    @McpTool(
            name = "update_template",
            title = "Update template draft",
            description =
                    "Change a template's draft (validated like create_template). Sends keep"
                            + " using the published revision until the template is published"
                            + " again.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('templates:write')")
    public TemplateResponse updateTemplate(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Template id") @NotNull UUID templateId,
            @McpToolParam(description = "Fields to change") @Valid @NotNull
                    UpdateTemplateRequest changes) {
        return templates.update(workspaceId, templateId, changes);
    }

    @McpTool(
            name = "publish_template",
            title = "Publish template",
            description =
                    "Publish the template's draft as a new revision with the current versions of"
                            + " its partials; new sends, sequences and campaign launches use it."
                            + " Also needed after a partial it uses changed. Preview it and"
                            + " confirm with the user first.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('templates:publish')")
    public TemplateResponse publishTemplate(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Template id") @NotNull UUID templateId) {
        return templates.publish(workspaceId, templateId, CurrentPrincipal.get().userId());
    }

    @McpTool(
            name = "delete_template",
            title = "Delete template",
            description =
                    "Delete a template with its draft and every published revision. Sends,"
                            + " sequences and campaigns that use its key fail afterwards. Cannot be"
                            + " undone; confirm with the user first.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = false,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('templates:write')")
    public DeletedResponse deleteTemplate(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Template id") @NotNull UUID templateId) {
        templates.delete(workspaceId, templateId);

        return DeletedResponse.of(templateId);
    }

    @McpTool(
            name = "list_template_revisions",
            title = "List template revisions",
            description =
                    "List the published revisions of a template, newest first (number, subject,"
                            + " publisher, time). Use get_template_revision for a revision's"
                            + " content, for example to compare it with the draft.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('templates:read')")
    public PageResponse<TemplateRevisionSummaryResponse> listTemplateRevisions(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Template id") @NotNull UUID templateId,
            @McpToolParam(description = McpToolParams.PAGE, required = false) @Min(0) Integer page,
            @McpToolParam(description = McpToolParams.SIZE, required = false) @Min(1) @Max(100)
                    Integer size) {
        return templates.revisions(
                workspaceId,
                templateId,
                Pagination.of(page, size, Sort.by(Sort.Direction.DESC, "revisionNumber")));
    }

    @McpTool(
            name = "get_template_revision",
            title = "Get template revision",
            description =
                    "Get one published revision of a template with its content and the partial"
                            + " revisions it was published with (pinned).",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('templates:read')")
    public TemplateRevisionResponse getTemplateRevision(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Template id") @NotNull UUID templateId,
            @McpToolParam(description = "Revision id from list_template_revisions") @NotNull
                    UUID revisionId) {
        return templates.revision(workspaceId, templateId, revisionId);
    }

    @McpTool(
            name = "send_template_test",
            title = "Send template test email",
            description =
                    "Render the template's draft and send it once to one address (ask the user"
                            + " which one) through the default provider, with the subject marked"
                            + " as a test. Uses sample data, an existing contact or a sample"
                            + " contact like preview_template (an existing contact needs the"
                            + " contacts:read permission). Sends a real email.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = false,
                            openWorldHint = true))
    @PreAuthorize("@authz.can('messages:send')")
    public TemplateTestResponse sendTemplateTest(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Template id") @NotNull UUID templateId,
            @McpToolParam(description = "to (address), optional data, contact or contactId")
                    @Valid
                    @NotNull
                    TestTemplateRequest test) {
        return previews.test(workspaceId, templateId, test);
    }
}
