// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import java.io.File;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** The SPI stays a plain-Java contract: only the JDK, no Spring, no LibreOutbox core. */
class ProviderApiArchitectureTest {

    @Test
    void given_spiClasses_when_checkingDependencies_then_onlyTheJdkIsUsed() {
        // GIVEN
        JavaClasses main =
                new ClassFileImporter()
                        .importPaths(
                                Arrays.stream(
                                                System.getProperty("architecture.mainClasses")
                                                        .split(File.pathSeparator))
                                        .map(Path::of)
                                        .toList());

        // WHEN
        var rule =
                classes()
                        .should()
                        .onlyDependOnClassesThat()
                        .resideInAnyPackage("com.libreoutbox.provider.api..", "java..")
                        .because("providers must be able to implement the SPI without frameworks");

        // THEN
        rule.check(main);
    }
}
