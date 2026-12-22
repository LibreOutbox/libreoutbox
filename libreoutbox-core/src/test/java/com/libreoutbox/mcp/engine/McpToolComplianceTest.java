// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.libreoutbox.common.security.WorkspaceRoleLookup;
import io.modelcontextprotocol.spec.McpSchema;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.util.ClassUtils;

/**
 * Directory publication rules (Claude connectors directory, ChatGPT apps) for every registered MCP
 * tool, so a new tool cannot skip them: snake_case names of at most 64 characters, a title, a
 * description, all four annotations stated and consistent with what the tool does, documented and
 * bounded input schemas, and an output schema.
 */
class McpToolComplianceTest {
    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9]*(_[a-z0-9]+)*");
    private static final List<String> READ_PREFIXES =
            List.of("list_", "get_", "find_", "search_", "estimate_", "preview_", "validate_");
    private static final List<String> DESTRUCTIVE_PREFIXES =
            List.of("delete_", "remove_", "cancel_", "confirm_", "send_");

    private final List<McpSchema.Tool> tools = registeredTools();

    @Test
    void given_registeredTools_when_listed_then_namesAreUniqueSnakeCaseAndShort() {
        // GIVEN
        List<String> names = tools.stream().map(McpSchema.Tool::name).toList();

        // WHEN
        // THEN
        assertThat(names).hasSizeGreaterThan(40).doesNotHaveDuplicates();
        assertThat(names)
                .allSatisfy(name -> {
                    assertThat(name).matches(NAME).hasSizeLessThanOrEqualTo(64);
                });
    }

    @Test
    void given_registeredTools_when_listed_then_everyToolHasTitleDescriptionAndAllHints() {
        // GIVEN
        // WHEN
        // THEN
        assertThat(tools)
                .allSatisfy(tool -> {
                    assertThat(tool.title())
                            .as(tool.name())
                            .isNotBlank()
                            .hasSizeLessThanOrEqualTo(60);
                    assertThat(tool.description()).as(tool.name()).hasSizeGreaterThanOrEqualTo(30);
                    McpSchema.ToolAnnotations hints = tool.annotations();
                    assertThat(hints).as(tool.name()).isNotNull();
                    assertThat(hints.title()).as(tool.name()).isEqualTo(tool.title());
                    assertThat(hints.readOnlyHint()).as(tool.name()).isNotNull();
                    assertThat(hints.destructiveHint()).as(tool.name()).isNotNull();
                    assertThat(hints.idempotentHint()).as(tool.name()).isNotNull();
                    assertThat(hints.openWorldHint()).as(tool.name()).isNotNull();
                });
    }

    @Test
    void given_registeredTools_when_listed_then_hintsMatchWhatTheToolDoes() {
        // GIVEN
        // WHEN
        // THEN
        assertThat(tools)
                .allSatisfy(tool -> {
                    McpSchema.ToolAnnotations hints = tool.annotations();
                    boolean reads = READ_PREFIXES.stream().anyMatch(tool.name()::startsWith);
                    boolean destroys =
                            DESTRUCTIVE_PREFIXES.stream().anyMatch(tool.name()::startsWith);

                    assertThat(hints.readOnlyHint())
                            .as(tool.name() + " readOnlyHint")
                            .isEqualTo(reads);

                    if (hints.readOnlyHint()) {
                        assertThat(hints.destructiveHint()).as(tool.name()).isFalse();
                        assertThat(hints.idempotentHint()).as(tool.name()).isTrue();
                        assertThat(hints.openWorldHint()).as(tool.name()).isFalse();
                    }

                    if (destroys) {
                        assertThat(hints.destructiveHint())
                                .as(tool.name() + " destructiveHint")
                                .isTrue();
                    }

                    if (tool.name().startsWith("send_")) {
                        assertThat(hints.openWorldHint())
                                .as(tool.name() + " openWorldHint")
                                .isTrue();
                    }
                });
    }

    @Test
    void given_toolsThatCanTriggerSequences_when_listed_then_openWorldHintIsSet() {
        // GIVEN
        Set<String> triggering =
                Set.of(
                        "create_contact",
                        "upsert_contact",
                        "update_contact",
                        "unsubscribe_contact",
                        "suppress_address",
                        "track_event",
                        "start_sequence");

        // WHEN
        List<McpSchema.Tool> listed =
                tools.stream().filter(tool -> triggering.contains(tool.name())).toList();

        // THEN
        assertThat(listed)
                .hasSameSizeAs(triggering)
                .allSatisfy(tool ->
                        assertThat(tool.annotations().openWorldHint()).as(tool.name()).isTrue());
    }

    @Test
    @SuppressWarnings("unchecked")
    void given_registeredTools_when_listed_then_inputSchemasAreDocumentedAndBounded() {
        // GIVEN
        // WHEN
        // THEN
        assertThat(tools)
                .allSatisfy(tool -> {
                    Map<String, Object> schema = tool.inputSchema();
                    assertThat(schema.get("type")).as(tool.name()).isEqualTo("object");
                    Map<String, Object> properties =
                            (Map<String, Object>) schema.getOrDefault("properties", Map.of());

                    properties.forEach((name, value) -> {
                        Map<String, Object> property = (Map<String, Object>) value;
                        String where = tool.name() + "." + name;
                        assertThat(property.get("description")).as(where).isNotNull();

                        if ("integer".equals(property.get("type"))) {
                            assertThat(property).as(where).containsKey("minimum");
                        }

                        if ("size".equals(name)) {
                            assertThat(property).as(where).containsKey("maximum");
                        }

                        if ("string".equals(property.get("type"))) {
                            assertThat(property.keySet())
                                    .as(where + " needs maxLength, format, enum or pattern")
                                    .containsAnyOf("maxLength", "format", "enum", "pattern");
                        }
                    });
                });
    }

    @Test
    @SuppressWarnings("unchecked")
    void given_registeredTools_when_listed_then_everyToolButListWorkspacesRequiresAWorkspace() {
        // GIVEN
        // WHEN
        // THEN
        assertThat(tools)
                .allSatisfy(tool -> {
                    List<String> required =
                            (List<String>) tool.inputSchema().getOrDefault("required", List.of());

                    if (tool.name().equals("list_workspaces")) {
                        assertThat(required).as(tool.name()).doesNotContain("workspaceId");
                    } else {
                        assertThat(required).as(tool.name()).contains("workspaceId");
                        assertThat(tool.description()).as(tool.name()).isNotBlank();
                    }
                });
    }

    @Test
    void given_registeredTools_when_listed_then_everyToolDeclaresAnObjectOutputSchema() {
        // GIVEN
        // WHEN
        // THEN
        assertThat(tools)
                .allSatisfy(tool -> {
                    assertThat(tool.outputSchema()).as(tool.name()).isNotNull();
                    assertThat(tool.outputSchema().get("type")).as(tool.name()).isEqualTo("object");
                });
    }

    @Test
    void given_defaults_when_read_then_serverNameVersionAndInstructionsAreSet() throws Exception {
        // GIVEN
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("libreoutbox-defaults.yml"));

        // WHEN
        Properties defaults = yaml.getObject();

        // THEN
        assertThat(defaults.getProperty("spring.ai.mcp.server.name")).isEqualTo("libreoutbox");
        assertThat(defaults.getProperty("spring.ai.mcp.server.version")).isNotBlank();
        assertThat(defaults.getProperty("spring.ai.mcp.server.instructions"))
                .contains("list_workspaces")
                .contains("workspaceId")
                .contains("prepare")
                .contains("explicit approval");
        assertThat(defaults.getProperty("spring.ai.mcp.server.streamable-http.mcp-endpoint"))
                .isEqualTo("/mcp");
    }

    /** Every tool bean in the MCP API package, built with mocked collaborators. */
    private static List<McpSchema.Tool> registeredTools() {
        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AssignableTypeFilter(McpToolSet.class));
        List<Object> beans = new ArrayList<>();

        scanner.findCandidateComponents("com.libreoutbox.mcp.api")
                .forEach(definition -> beans.add(instantiate(definition.getBeanClassName())));

        return new McpToolCatalog(beans, new McpToolExecutor(mock(WorkspaceRoleLookup.class)))
                .specifications().stream().map(s -> s.tool()).toList();
    }

    private static Object instantiate(String className) {
        try {
            Class<?> type =
                    ClassUtils.forName(className, McpToolComplianceTest.class.getClassLoader());
            Constructor<?> constructor = type.getDeclaredConstructors()[0];
            Object[] arguments =
                    Arrays.stream(constructor.getParameterTypes()).map(p -> mock(p)).toArray();

            return constructor.newInstance(arguments);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
