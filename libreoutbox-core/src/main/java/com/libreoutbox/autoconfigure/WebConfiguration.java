// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.autoconfigure;

import com.libreoutbox.common.config.PaginationProperties;
import com.libreoutbox.common.web.ApiPaths;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.web.config.PageableHandlerMethodArgumentResolverCustomizer;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerTypePredicate;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Serves every LibreOutbox controller under {@link ApiPaths#API}. The prefix is applied centrally
 * (like Spring's own path-prefix support) so controllers declare only their versioned path, and
 * controllers of a host application or of libraries (springdoc, actuator) keep their own paths.
 * Offset-paged endpoints take a {@code Pageable} whose size is bounded by {@link
 * PaginationProperties}.
 */
@Configuration(proxyBeanMethods = false)
class WebConfiguration implements WebMvcConfigurer {
    static final String CONTROLLER_PACKAGE = "com.libreoutbox";

    @Override
    public void configurePathMatch(PathMatchConfigurer configurer) {
        configurer.addPathPrefix(
                ApiPaths.API,
                HandlerTypePredicate.forBasePackage(CONTROLLER_PACKAGE)
                        .and(HandlerTypePredicate.forAnnotation(RestController.class)));
    }

    /**
     * Zero-based {@code page}, {@code size} and {@code sort} parameters; a size above the maximum
     * is clamped. Endpoints restrict {@code sort} with their {@code SortPolicy}.
     */
    @Bean
    PageableHandlerMethodArgumentResolverCustomizer pageableCustomizer(
            PaginationProperties pagination) {
        return resolver -> {
            resolver.setMaxPageSize(pagination.maxSize());
            resolver.setFallbackPageable(
                    PageRequest.of(0, Math.min(pagination.defaultSize(), pagination.maxSize())));
            resolver.setOneIndexedParameters(false);
        };
    }
}
