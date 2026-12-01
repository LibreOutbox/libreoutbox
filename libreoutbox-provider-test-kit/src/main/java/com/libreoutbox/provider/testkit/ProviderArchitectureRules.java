// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.testkit;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideOutsideOfPackages;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Module boundaries of provider modules: a provider depends only on the provider SPI (and
 * libraries), never on LibreOutbox core or on another provider, so it can be added to or removed
 * from an installation by changing the classpath alone.
 */
public final class ProviderArchitectureRules {
    private static final String LIBREOUTBOX = "com.libreoutbox..";
    private static final String SPI = "com.libreoutbox.provider.api..";

    private ProviderArchitectureRules() {}

    /** The rule for the provider whose code lives in {@code providerPackage}. */
    public static ArchRule onlyDependsOnTheSpi(String providerPackage) {
        return noClasses()
                .that()
                .resideInAPackage(providerPackage + "..")
                .should()
                .dependOnClassesThat(
                        resideInAPackage(LIBREOUTBOX)
                                .and(resideOutsideOfPackages(providerPackage + "..", SPI)))
                .because("providers depend only on libreoutbox-provider-api");
    }

    /** Checks {@link #onlyDependsOnTheSpi} against the provider's main classes. */
    public static void check(JavaClasses mainClasses, String providerPackage) {
        onlyDependsOnTheSpi(providerPackage).check(mainClasses);
    }
}
