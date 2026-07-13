package com.dmnkels.vacationplanner.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/**
 * Architektur-Regeln (M13), die die Modularität des Monolithen automatisch durchsetzen.
 * Schützt vor schleichender Kopplung – das wichtigste Werkzeug des Architekten.
 */
class ArchitectureRulesTest {

    private static JavaClasses classes;

    @BeforeAll
    static void importClasses() {
        classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.dmnkels.vacationplanner");
    }

    /** Domain-Schicht bleibt rein: kein JPA, kein Web, keine Infra/Interfaces. */
    @Test
    void domainLayerIsFreeOfInfrastructure() {
        classes().that().resideInAPackage("..domain..")
                .should().onlyDependOnClassesThat().resideInAnyPackage(
                        "com.dmnkels.vacationplanner.common..",
                        "com.dmnkels.vacationplanner..domain..",
                        "java..",
                        "jakarta.annotation..",
                        "org.slf4j..")
                .because("Domäne darf nicht von Persistenz/Web/Infra wissen (DDD).")
                .check(classes);
    }

    /** JPA darf nur in der Infrastruktur auftauchen. */
    @Test
    void persistenceOnlyInInfrastructure() {
        noClasses().that().resideOutsideOfPackages("..infrastructure..", "..messaging..")
                .should().dependOnClassesThat().resideInAPackage("jakarta.persistence..")
                .because("JPA ist ein Infra-Detail (Persistenz/Outbox), gehört nicht in Domain/Application/Interfaces.")
                .check(classes);
    }

    /** Keine Zyklen über Module-Pakete hinweg. */
    @Test
    void noCyclesAcrossPackages() {
        slices().matching("com.dmnkels.vacationplanner.(*)..")
                .should().beFreeOfCycles()
                .check(classes);
    }

    /** Controller leben ausschließlich in ..interfaces.rest. */
    @Test
    void controllersOnlyInInterfacesRest() {
        classes().that().areAnnotatedWith("org.springframework.web.bind.annotation.RestController")
                .should().resideInAPackage("..interfaces.rest..")
                .because("REST-Adapter gehören in die interfaces-Schicht.")
                .check(classes);
    }
}
