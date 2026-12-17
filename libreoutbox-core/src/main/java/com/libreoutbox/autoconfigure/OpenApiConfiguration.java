// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.autoconfigure;

import com.libreoutbox.common.api.RecordNullabilityModelConverter;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * OpenAPI metadata, the two authentication schemes (API key bearer, session cookie), the error
 * responses every operation shares and the required/nullable convention of response records.
 */
@Configuration(proxyBeanMethods = false)
class OpenApiConfiguration {
    static final String ERROR_SCHEMA = "#/components/schemas/ErrorResponse";

    private static final PathPatternParser PATTERNS = new PathPatternParser();
    private static final List<PathPattern> PUBLIC_PATHS =
            Stream.of(SecurityConfiguration.PUBLIC_API_PATHS, SecurityConfiguration.OAUTH_PATHS)
                    .flatMap(Arrays::stream)
                    .map(PATTERNS::parse)
                    .toList();

    /**
     * Documents the failures that can happen on every operation in the shared error shape: 401 and
     * 403 on authenticated operations, 500 everywhere. Operations keep their own, more specific
     * error responses.
     */
    @Bean
    OpenApiCustomizer libreOutboxErrorResponses() {
        return openApi -> {
            if (openApi.getPaths() == null) {
                return;
            }

            openApi.getPaths()
                    .forEach((path, item) ->
                            item.readOperations()
                                    .forEach(operation -> addErrorResponses(path, operation)));
        };
    }

    static void addErrorResponses(String path, Operation operation) {
        ApiResponses responses = operation.getResponses();

        if (responses == null) {
            responses = new ApiResponses();
            operation.setResponses(responses);
        }

        if (!isPublic(path)) {
            addIfAbsent(responses, "401", "Missing, invalid or expired credentials");
            addIfAbsent(responses, "403", "Missing permission, workspace or CSRF token");
        }

        addIfAbsent(responses, "500", "Unexpected error (details are only in the server logs)");
    }

    private static boolean isPublic(String path) {
        PathContainer container = PathContainer.parsePath(path);

        return PUBLIC_PATHS.stream().anyMatch(pattern -> pattern.matches(container));
    }

    private static void addIfAbsent(ApiResponses responses, String status, String description) {
        if (responses.containsKey(status)) {
            return;
        }

        responses.addApiResponse(
                status,
                new ApiResponse()
                        .description(description)
                        .content(
                                new Content()
                                        .addMediaType(
                                                "application/json",
                                                new MediaType()
                                                        .schema(
                                                                new Schema<>()
                                                                        .$ref(ERROR_SCHEMA)))));
    }

    /**
     * Marks response record components as required unless they are {@code @Nullable}, so generated
     * clients know which fields are always present.
     */
    @Bean
    RecordNullabilityModelConverter libreOutboxRecordNullability() {
        return new RecordNullabilityModelConverter();
    }

    @Bean
    @ConditionalOnMissingBean
    OpenAPI libreOutboxOpenApi() {
        return new OpenAPI()
                .info(
                        new Info()
                                .title("LibreOutbox API")
                                .description(
                                        "Open-source email automation: contacts, templates, sequences, campaigns.")
                                .version("v1")
                                .license(
                                        new License()
                                                .name("AGPL-3.0-only")
                                                .url("https://www.gnu.org/licenses/agpl-3.0.html")))
                .components(
                        new Components()
                                .addSecuritySchemes(
                                        "apiKey",
                                        new SecurityScheme()
                                                .type(SecurityScheme.Type.HTTP)
                                                .scheme("bearer")
                                                .description(
                                                        "Workspace API key: Authorization: Bearer lo_..."))
                                .addSecuritySchemes(
                                        "session",
                                        new SecurityScheme()
                                                .type(SecurityScheme.Type.APIKEY)
                                                .in(SecurityScheme.In.COOKIE)
                                                .name("LO_SESSION")
                                                .description(
                                                        "Browser session; also send X-XSRF-TOKEN and X-Workspace-Id")))
                .addSecurityItem(new SecurityRequirement().addList("apiKey"))
                .addSecurityItem(new SecurityRequirement().addList("session"));
    }
}
