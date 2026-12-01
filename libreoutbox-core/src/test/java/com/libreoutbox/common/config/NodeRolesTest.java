// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.env.MockEnvironment;

class NodeRolesTest {
    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(RoleBeans.class);

    @ParameterizedTest
    @CsvSource({
        "'api,worker,scheduler', true, true, true",
        "'api', true, false, false",
        "'worker', false, true, false",
        "'scheduler', false, false, true",
        "'api,worker', true, true, false",
        "'api,scheduler', true, false, true",
        "'WORKER, Scheduler', false, true, true"
    })
    void given_roles_when_startingContext_then_onlyBeansOfThoseRolesExist(
            String roles, boolean api, boolean worker, boolean scheduler) {
        // WHEN
        var result = runner.withPropertyValues(NodeRoles.PROPERTY + "=" + roles);

        // THEN
        result.run(context -> {
            assertThat(context.containsBean("apiBean")).isEqualTo(api);
            assertThat(context.containsBean("workerBean")).isEqualTo(worker);
            assertThat(context.containsBean("schedulerBean")).isEqualTo(scheduler);
        });
    }

    @Test
    void given_noRolesConfigured_when_reading_then_everyRole() {
        // GIVEN
        MockEnvironment environment = new MockEnvironment();

        // WHEN
        Set<NodeRole> roles = NodeRoles.of(environment);

        // THEN
        assertThat(roles).isEqualTo(EnumSet.allOf(NodeRole.class));
    }

    @Configuration(proxyBeanMethods = false)
    static class RoleBeans {
        @Bean
        @ConditionalOnNodeRole(NodeRole.API)
        String apiBean() {
            return "api";
        }

        @Bean
        @ConditionalOnNodeRole(NodeRole.WORKER)
        String workerBean() {
            return "worker";
        }

        @Bean
        @ConditionalOnNodeRole(NodeRole.SCHEDULER)
        String schedulerBean() {
            return "scheduler";
        }
    }
}
