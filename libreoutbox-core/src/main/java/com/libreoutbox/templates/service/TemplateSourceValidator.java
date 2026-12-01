// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.service;

import com.libreoutbox.common.api.dto.FieldErrorResponse;
import com.libreoutbox.templates.engine.RendererClient;
import com.libreoutbox.templates.engine.RendererException;
import com.libreoutbox.templates.model.RendererTemplate;
import com.libreoutbox.templates.model.RendererValidateRequest;
import com.libreoutbox.templates.model.RendererValidation;
import com.libreoutbox.templates.model.ResolvedPartial;
import com.libreoutbox.templates.model.TemplateContent;
import com.libreoutbox.templates.model.ValidatedContent;
import com.libreoutbox.templates.validation.TemplateContentValidator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Validates template and partial sources through the renderer's {@code /v1/validate}, with exactly
 * the partials they reach in their workspace, and applies LibreOutbox's own rules. Runs outside
 * database transactions (the partial lookup has its own short read-only transaction). Problems
 * become {@code VALIDATION_FAILED} field errors with the renderer's stable codes and positions; an
 * unavailable renderer becomes {@code SERVICE_UNAVAILABLE}.
 */
@Component
@RequiredArgsConstructor
public class TemplateSourceValidator {
    static final String TOO_MANY_PARTIALS = "TEMPLATE_TOO_MANY_PARTIALS";

    /** The renderer's limit of partials per request. */
    static final int RENDERER_MAX_PARTIALS = 100;

    private final RendererClient renderer;
    private final PartialResolver resolver;
    private final TemplateContentValidator rules;

    /** Validates template content; throws {@code ApiException} when it is not acceptable. */
    public ValidatedContent template(UUID workspaceId, TemplateContent content) {
        Set<String> direct =
                PartialNames.in(
                        content.subject(), content.preheader(), content.html(), content.text());
        Map<String, ResolvedPartial> resolved = resolver.resolve(workspaceId, direct, null);
        requireFewPartials(resolved, "html");
        RendererValidation result = validate(RendererTemplate.of(content), resolved);
        List<FieldErrorResponse> errors =
                new ArrayList<>(TemplateErrors.toFieldErrors(result.errors(), null, null));

        if (result.valid()) {
            errors.addAll(rules.check(content, result.variables()));
        }

        if (!errors.isEmpty()) {
            throw TemplateErrors.invalid(errors);
        }

        return validated(result, direct, resolved, null);
    }

    /**
     * Validates a partial's new content, used both as a plain partial and as a layout (through a
     * partial block), with the partials it reaches; problems are reported on {@code content}.
     */
    public ValidatedContent partial(UUID workspaceId, String key, String content) {
        Set<String> direct = PartialNames.in(content);
        direct.remove(key);
        ResolvedPartial self = new ResolvedPartial(key, null, content, List.copyOf(direct));
        Map<String, ResolvedPartial> resolved = resolver.resolve(workspaceId, Set.of(key), self);
        requireFewPartials(resolved, "content");
        RendererTemplate usage = new RendererTemplate(null, null, partialBlock(key), null);
        RendererValidation result = validate(usage, resolved);

        if (!result.errors().isEmpty() || !result.valid()) {
            throw TemplateErrors.invalid(
                    TemplateErrors.toFieldErrors(result.errors(), "content", key));
        }

        return validated(result, direct, resolved, key);
    }

    private RendererValidation validate(
            RendererTemplate template, Map<String, ResolvedPartial> resolved) {
        Map<String, String> sources = new LinkedHashMap<>();
        resolved.values().forEach(partial -> sources.put(partial.key(), partial.content()));

        try {
            return renderer.validate(new RendererValidateRequest(template, sources));
        } catch (RendererException exception) {
            throw TemplateErrors.fromRenderer(exception);
        }
    }

    private static ValidatedContent validated(
            RendererValidation result,
            Collection<String> direct,
            Map<String, ResolvedPartial> resolved,
            String self) {
        List<String> partials =
                result.partials().stream().filter(name -> !name.equals(self)).toList();
        List<String> directUsed = direct.stream().filter(partials::contains).toList();
        List<ResolvedPartial> used =
                partials.stream().map(resolved::get).filter(partial -> partial != null).toList();

        return new ValidatedContent(result.variables(), partials, directUsed, used);
    }

    private static void requireFewPartials(Map<String, ResolvedPartial> resolved, String field) {
        if (resolved.size() > RENDERER_MAX_PARTIALS) {
            throw TemplateErrors.invalid(
                    List.of(
                            new FieldErrorResponse(
                                    field,
                                    TOO_MANY_PARTIALS,
                                    "uses more than " + RENDERER_MAX_PARTIALS + " partials")));
        }
    }

    /** {@code {{#> name}}{{/name}}}: renders the partial as a layout with an empty block. */
    private static String partialBlock(String name) {
        return "{{#> " + name + "}}{{/" + name + "}}";
    }
}
