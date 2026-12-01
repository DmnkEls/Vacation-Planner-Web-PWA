package com.dmnkels.vacationplanner.notifications.domain;

/** Liefert das Schlüsselpaar für Web Push; legt es beim ersten Aufruf an (genau eine Zeile, siehe V1202). */
public interface PushKeyRepository {

    PushKeys getOrCreate();
}
