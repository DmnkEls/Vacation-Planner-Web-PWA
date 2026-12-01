package com.dmnkels.vacationplanner.packing.application;

import com.dmnkels.vacationplanner.common.domain.TripStarter;
import com.dmnkels.vacationplanner.packing.domain.PackingTemplate;
import com.dmnkels.vacationplanner.packing.domain.PackingTemplateRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Neue Reisen starten mit den Standard-Vorlagen des Organisators (#50) – in der Transaktion des Anlegens
 * (ADR-0026), damit die Packliste direkt nach dem Anlegen steht. Die Einträge sind Kopien wie beim
 * Anhängen von Hand; was in mehreren Standard-Vorlagen vorkommt, wird nur einmal angelegt.
 */
@Component
public class PackingTripStarter implements TripStarter {

    private final PackingTemplateRepository templates;
    private final PackingService packing;

    public PackingTripStarter(PackingTemplateRepository templates, PackingService packing) {
        this.templates = templates;
        this.packing = packing;
    }

    @Override
    @Transactional
    public void onStart(UUID tripId, UUID organizerId) {
        for (UUID templateId : templates.defaultTemplateIdsOf(organizerId)) {
            templates.findById(templateId)
                    .filter(t -> t.ownerId().equals(organizerId))
                    .map(PackingTemplate::texts)
                    .ifPresent(texts -> packing.appendAll(tripId, texts));
        }
    }
}
