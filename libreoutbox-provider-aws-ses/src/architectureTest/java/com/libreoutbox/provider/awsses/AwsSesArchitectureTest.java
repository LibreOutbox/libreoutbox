// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.awsses;

import com.libreoutbox.provider.testkit.ProviderArchitectureRules;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import java.io.File;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class AwsSesArchitectureTest {

    @Test
    void given_awssesProvider_when_checkingDependencies_then_onlyTheSpiIsUsed() {
        // GIVEN
        var main =
                new ClassFileImporter()
                        .importPaths(
                                Arrays.stream(
                                                System.getProperty("architecture.mainClasses")
                                                        .split(File.pathSeparator))
                                        .map(Path::of)
                                        .toList());

        // WHEN
        // THEN
        ProviderArchitectureRules.check(main, "com.libreoutbox.provider.awsses");
    }
}
