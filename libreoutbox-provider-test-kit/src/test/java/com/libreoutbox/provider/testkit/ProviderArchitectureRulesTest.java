// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.testkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

class ProviderArchitectureRulesTest {

    @Test
    void given_classesOnlyUsingTheSpi_when_check_then_passes() {
        // GIVEN
        JavaClasses classes =
                new ClassFileImporter().importClasses(EmailProviderContractTest.class);

        // WHEN
        Throwable failure =
                catchThrowable(() ->
                        ProviderArchitectureRules.check(
                                classes, "com.libreoutbox.provider.testkit"));

        // THEN
        assertThat(failure).isNull();
    }

    @Test
    void given_providerPackage_when_buildingRule_then_ruleExplainsTheBoundary() {
        // WHEN
        String description =
                ProviderArchitectureRules.onlyDependsOnTheSpi("com.libreoutbox.provider.x")
                        .getDescription();

        // THEN
        assertThat(description).contains("com.libreoutbox.provider.x", "libreoutbox-provider-api");
    }
}
