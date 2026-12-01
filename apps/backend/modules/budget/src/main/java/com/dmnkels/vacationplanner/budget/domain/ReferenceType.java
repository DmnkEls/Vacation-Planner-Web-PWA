package com.dmnkels.vacationplanner.budget.domain;

/**
 * Art des Eintrags, auf den sich eine Kostenposition bezieht. Das Budget-Modul kennt nur Typ und Id – es liest
 * weder Unterkunft noch Strecke oder Aktivität (Fachmodule kennen sich nicht, siehe Architekturregeln).
 */
public enum ReferenceType {
    ACCOMMODATION,
    ROUTE,
    ACTIVITY
}
