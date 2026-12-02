package com.dmnkels.vacationplanner.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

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

    /**
     * „Heute“ nur über die Clock (#80): Der Container läuft in UTC, {@code app.time-zone} ist Europe/Berlin.
     * {@code LocalDate.now()} ohne Argument lieferte zwischen 0 und 1/2 Uhr noch den Vortag.
     */
    @Test
    void todayComesFromTheClock() {
        noClasses().should().callMethod(LocalDate.class, "now")
                .orShould().callMethod(LocalDateTime.class, "now")
                .because("„heute“ hängt von der Zeitzone ab – LocalDate.now(clock) mit der Clock-Bean nutzen.")
                .check(classes);
    }

    /** Keine Zyklen über Module-Pakete hinweg. */
    @Test
    void noCyclesAcrossPackages() {
        slices().matching("com.dmnkels.vacationplanner.(*)..")
                .should().beFreeOfCycles()
                .check(classes);
    }

    /**
     * Fachmodule kennen sich nicht untereinander – nur den Shared Kernel {@code common}
     * (Ports, Events, Fehlertypen). Bootstrap verdrahtet alles.
     */
    @Test
    void modulesOnlyKnowEachOtherThroughCommon() {
        List<String> modules = List.of(
                "trips", "savings", "collaboration", "expenses", "packing", "accommodation", "activities", "itinerary", "budget", "deadlines", "integrations", "notifications", "costsplit", "leave");
        for (String module : modules) {
            String[] others = modules.stream()
                    .filter(other -> !other.equals(module))
                    .map(other -> "com.dmnkels.vacationplanner." + other + "..")
                    .toArray(String[]::new);
            noClasses().that().resideInAPackage("com.dmnkels.vacationplanner." + module + "..")
                    .should().dependOnClassesThat().resideInAnyPackage(others)
                    .because("Module koppeln nur über common-Ports und Events (ADR-0002, ADR-0007).")
                    .check(classes);
        }
    }

    /** Kein Modul greift auf die Verdrahtung (bootstrap: messaging, security, web) zu. */
    @Test
    void modulesDoNotDependOnBootstrap() {
        noClasses().that().resideInAnyPackage(
                        "..trips..", "..savings..", "..collaboration..", "..expenses..",
                        "..packing..", "..accommodation..", "..activities..", "..itinerary..", "..budget..", "..deadlines..", "..integrations..", "..notifications..", "..costsplit..", "..leave..", "..common..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "com.dmnkels.vacationplanner.messaging..",
                        "com.dmnkels.vacationplanner.security..",
                        "com.dmnkels.vacationplanner.web..")
                .because("Abhängigkeitsrichtung: bootstrap → Module → common.")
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
