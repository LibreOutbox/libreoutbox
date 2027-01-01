// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.Entity;
import java.io.File;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Package boundaries, security and naming rules of the code base. */
class ArchitectureTest {
    private static final String ROOT = "com.libreoutbox";

    private static JavaClasses main;
    private static JavaClasses tests;

    @BeforeAll
    static void importClasses() {
        main = importFrom("architecture.mainClasses");
        tests = importFrom("architecture.testClasses");
    }

    @Test
    void given_coreClasses_when_checkingDependencies_then_onlyTheProviderSpiIsUsed() {
        // GIVEN
        var rule =
                noClasses()
                        .that()
                        .resideInAPackage(ROOT + "..")
                        .should()
                        .dependOnClassesThat()
                        .resideInAnyPackage(
                                ROOT + ".provider.smtp..",
                                ROOT + ".provider.brevo..",
                                ROOT + ".provider.resend..",
                                ROOT + ".provider.console..",
                                ROOT + ".provider.testkit..")
                        .because(
                                "core depends only on libreoutbox-provider-api; providers plug in by classpath");

        // WHEN
        // THEN
        rule.check(main);
    }

    @Test
    void given_commonPackage_when_checkingDependencies_then_itNeverDependsOnFeatures() {
        // GIVEN
        var rule =
                noClasses()
                        .that()
                        .resideInAPackage(ROOT + ".common..")
                        .should()
                        .dependOnClassesThat(isFeatureClass())
                        .because("shared code must stay independent of features");

        // WHEN
        // THEN
        rule.check(main);
    }

    @Test
    void given_spiPackage_when_checkingDependencies_then_itOnlyDependsOnCommonAndLibraries() {
        // GIVEN
        var rule =
                noClasses()
                        .that()
                        .resideInAPackage(ROOT + ".spi..")
                        .should()
                        .dependOnClassesThat(isFeatureClass())
                        .because("SPIs are the stable extension contract for private editions");

        // WHEN
        // THEN
        rule.check(main);
    }

    @Test
    void given_featurePackages_when_checkingDependencies_then_thereAreNoCycles() {
        // GIVEN
        var rule = slices().matching(ROOT + ".(*)..").should().beFreeOfCycles();

        // WHEN
        // THEN
        rule.check(main);
    }

    @Test
    void given_repositories_when_checkingAccess_then_onlyTheirOwnFeatureUsesThem() {
        // GIVEN
        var rule =
                classes()
                        .that()
                        .resideInAPackage(ROOT + ".*.repository..")
                        .should(beAccessedOnlyFromTheirFeature())
                        .because("features talk to each other through services");

        // WHEN
        // THEN
        rule.check(main);
    }

    @Test
    void given_controllers_when_checkingEndpoints_then_everyOperationDeclaresPreAuthorize() {
        // GIVEN
        var rule =
                methods()
                        .that()
                        .areDeclaredInClassesThat()
                        .areAnnotatedWith(RestController.class)
                        .and()
                        .arePublic()
                        .and()
                        .areMetaAnnotatedWith(RequestMapping.class)
                        .should()
                        .beAnnotatedWith(PreAuthorize.class)
                        .because("every API operation must state its permission explicitly");

        // WHEN
        // THEN
        rule.check(main);
    }

    @Test
    void given_controllers_when_checkingRoles_then_everyControllerRequiresTheApiRole() {
        // GIVEN
        var rule =
                classes()
                        .that()
                        .areAnnotatedWith(RestController.class)
                        .should()
                        .beAnnotatedWith(ConditionalOnNodeRole.class)
                        .because("worker and scheduler nodes must not serve the API");

        // WHEN
        // THEN
        rule.check(main);
    }

    @Test
    void given_mainCode_when_checkingInjection_then_noFieldInjectionIsUsed() {
        // GIVEN
        var rule =
                fields().should()
                        .notBeAnnotatedWith(Autowired.class)
                        .because("constructor injection keeps classes testable and immutable");

        // WHEN
        // THEN
        rule.check(main);
    }

    @Test
    void given_entities_when_checkingPackages_then_theyLiveInEntityPackages() {
        // GIVEN
        var rule =
                classes()
                        .that()
                        .areAnnotatedWith(Entity.class)
                        .should()
                        .resideInAPackage(ROOT + ".*.entity..");

        // WHEN
        // THEN
        rule.check(main);
    }

    @Test
    void given_testMethods_when_checkingNames_then_theyFollowGivenWhenThen() {
        // GIVEN
        var rule =
                methods()
                        .that()
                        .areAnnotatedWith(Test.class)
                        .or()
                        .areAnnotatedWith(ParameterizedTest.class)
                        .should()
                        .haveNameMatching("given_[A-Za-z0-9]+_when_[A-Za-z0-9]+_then_[A-Za-z0-9]+")
                        .because("test names describe state, behaviour and outcome");

        // WHEN
        // THEN
        rule.check(tests);
    }

    private static DescribedPredicate<JavaClass> isFeatureClass() {
        return DescribedPredicate.describe(
                "feature classes",
                javaClass -> {
                    String feature = featureOf(javaClass);

                    return feature != null && !feature.equals("common") && !feature.equals("spi");
                });
    }

    private static ArchCondition<JavaClass> beAccessedOnlyFromTheirFeature() {
        return new ArchCondition<>("be accessed only from their own feature") {
            @Override
            public void check(JavaClass repository, ConditionEvents events) {
                String feature = featureOf(repository);

                repository.getAccessesToSelf().stream()
                        .filter(access -> !feature.equals(featureOf(access.getOriginOwner())))
                        .forEach(access ->
                                events.add(
                                        SimpleConditionEvent.violated(
                                                access, access.getDescription())));
            }
        };
    }

    /** The top-level package below com.libreoutbox, or null outside the project. */
    private static String featureOf(JavaClass javaClass) {
        String name = javaClass.getPackageName();

        if (!name.startsWith(ROOT + ".")) {
            return null;
        }

        String rest = name.substring(ROOT.length() + 1);
        int dot = rest.indexOf('.');

        return dot < 0 ? rest : rest.substring(0, dot);
    }

    private static JavaClasses importFrom(String property) {
        String paths = System.getProperty(property);
        ClassFileImporter importer =
                new ClassFileImporter()
                        .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_JARS);

        return importer.importPaths(
                Arrays.stream(paths.split(File.pathSeparator, -1))
                        .filter(path -> !path.isBlank())
                        .map(Path::of)
                        .filter(path -> path.toFile().exists())
                        .toList());
    }
}
