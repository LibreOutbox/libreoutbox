// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.engine;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.common.security.Permission;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.ai.mcp.annotation.method.tool.utils.McpJsonSchemaGenerator;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.method.MethodToolCallback;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.ReflectionUtils;

/**
 * The MCP tools: every {@code @McpTool} method of the tool beans, registered only through {@link
 * McpToolExecutor} (Spring AI's annotation scanner is off), so every call runs with the caller's
 * security context, method security and Bean Validation of the proxied bean, and safe error
 * translation.
 *
 * <p>Every tool is published with what the Claude and ChatGPT connector directories require: a
 * unique snake_case name of at most 64 characters, a human-readable title, a description, all four
 * annotations (read-only, destructive, idempotent, open-world) stated explicitly, an input schema
 * with the Bean Validation bounds ({@link McpInputSchemas}) and an output schema of the structured
 * result ({@link McpOutputSchemas}). A tool without a {@code @PreAuthorize} permission check, a
 * title, a description or parameter descriptions is a programming error and fails at start-up.
 *
 * <p>Tools that act in a workspace take a {@code workspaceId} argument and state their permission
 * with {@code @authz.can('...')}; the executor checks the workspace against the caller's grant and
 * membership first. The few tools without a workspace ({@code list_workspaces}) declare another
 * {@code @PreAuthorize} check.
 */
public final class McpToolCatalog {
    /** Directory rules: snake_case, at most 64 characters. */
    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9]*(_[a-z0-9]+)*");

    private static final int MAX_NAME_LENGTH = 64;

    private final List<SyncToolSpecification> specifications;
    private final Map<String, Set<Permission>> permissions;

    public McpToolCatalog(List<Object> toolBeans, McpToolExecutor executor) {
        Map<String, Set<Permission>> required = new LinkedHashMap<>();
        this.specifications =
                toolBeans.stream()
                        .flatMap(bean ->
                                Arrays.stream(
                                                ReflectionUtils.getUniqueDeclaredMethods(
                                                        AopUtils.getTargetClass(bean)))
                                        .filter(m ->
                                                AnnotatedElementUtils.hasAnnotation(
                                                        m, McpTool.class))
                                        .map(m -> specification(bean, m, executor, required)))
                        .toList();
        this.permissions = Map.copyOf(required);
    }

    public List<SyncToolSpecification> specifications() {
        return specifications;
    }

    /** The permissions each tool needs, by tool name. */
    public Map<String, Set<Permission>> permissions() {
        return permissions;
    }

    private static SyncToolSpecification specification(
            Object bean,
            Method method,
            McpToolExecutor executor,
            Map<String, Set<Permission>> required) {
        McpTool annotation = AnnotatedElementUtils.findMergedAnnotation(method, McpTool.class);
        String name = annotation.name().isBlank() ? method.getName() : annotation.name();
        requirePublishable(name, annotation, method);
        Set<Permission> needed = McpToolPermissions.of(method);
        boolean workspaceScoped = isWorkspaceScoped(method);

        PreAuthorize check = AnnotatedElementUtils.findMergedAnnotation(method, PreAuthorize.class);

        if (check == null || check.value().contains("@authz.can") != workspaceScoped) {
            throw new IllegalStateException(
                    "MCP tool "
                            + name
                            + " must take a workspaceId and declare its workspace permission with"
                            + " @PreAuthorize(\"@authz.can('...')\"), or take no workspaceId and"
                            + " declare another @PreAuthorize check");
        }

        if (required.put(name, needed) != null) {
            throw new IllegalStateException("Duplicate MCP tool " + name);
        }

        ToolDefinition definition =
                ToolDefinition.builder()
                        .name(name)
                        .description(annotation.description())
                        .inputSchema(McpJsonSchemaGenerator.generateForMethodInput(method))
                        .build();
        MethodToolCallback callback =
                MethodToolCallback.builder()
                        .toolDefinition(definition)
                        .toolMethod(method)
                        .toolObject(bean)
                        .build();
        McpTool.McpAnnotations hints = annotation.annotations();
        McpSchema.Tool tool =
                McpSchema.Tool.builder(
                                name,
                                McpInputSchemas.refine(
                                        Json.readMap(definition.inputSchema()), method))
                        .title(annotation.title())
                        .description(annotation.description())
                        .outputSchema(McpOutputSchemas.of(method))
                        .annotations(
                                McpSchema.ToolAnnotations.builder()
                                        .title(annotation.title())
                                        .readOnlyHint(hints.readOnlyHint())
                                        .destructiveHint(hints.destructiveHint())
                                        .idempotentHint(hints.idempotentHint())
                                        .openWorldHint(hints.openWorldHint())
                                        .build())
                        .build();

        return SyncToolSpecification.builder()
                .tool(tool)
                .callHandler((context, request) ->
                        executor.call(context, request, callback, needed, workspaceScoped))
                .build();
    }

    /** Whether the tool acts in a workspace, selected by its {@code workspaceId} argument. */
    static boolean isWorkspaceScoped(Method method) {
        return Arrays.stream(method.getParameters())
                .anyMatch(p ->
                        McpToolExecutor.WORKSPACE_ID.equals(p.getName())
                                && UUID.class.equals(p.getType()));
    }

    /** Fails start-up when a tool lacks what directory publication requires. */
    private static void requirePublishable(String name, McpTool annotation, Method method) {
        if (name.length() > MAX_NAME_LENGTH || !NAME.matcher(name).matches()) {
            throw new IllegalStateException(
                    "MCP tool name " + name + " must be snake_case of at most 64 characters");
        }

        if (annotation.title().isBlank() || annotation.description().isBlank()) {
            throw new IllegalStateException("MCP tool " + name + " needs a title and description");
        }

        for (Parameter parameter : method.getParameters()) {
            McpToolParam param =
                    AnnotatedElementUtils.findMergedAnnotation(parameter, McpToolParam.class);

            if (param == null || param.description().isBlank()) {
                throw new IllegalStateException(
                        "Parameter "
                                + parameter.getName()
                                + " of MCP tool "
                                + name
                                + " needs a description");
            }
        }
    }
}
