package com.dmnkels.vacationplanner.integrations.names;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class PlaceNameTranslatorTest {

    /** Wikidata-Ersatz: kennt den Namen, kennt ihn nicht, antwortet nicht oder zu spät. */
    static final class FakeNames extends WikidataNames {
        final CountDownLatch go = new CountDownLatch(1);
        String known;
        boolean down;
        boolean slow;
        int asked;

        FakeNames() {
            super(null, JsonMapper.builder().build());
        }

        @Override public Optional<String> find(String name) {
            asked++;
            if (down) {
                throw new IllegalStateException("offline");
            }
            if (slow) {
                try {
                    go.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            return Optional.ofNullable(known);
        }
    }

    final FakeNames names = new FakeNames();
    final PlaceNameTranslator translator = new PlaceNameTranslator(names);

    @Test
    void wikidata_geht_vor() {
        names.known = "Ueshima-Kaffee";

        assertThat(translator.translate("上島珈琲店")).contains("Ueshima-Kaffee");
        assertThat(translator.translate("カフェ")).as("auch vor der Umschrift").contains("Ueshima-Kaffee");
    }

    @Test
    void sonst_zaehlt_die_feste_umschrift() {
        assertThat(translator.translate("たちこま")).contains("Tachikoma");
        assertThat(translator.translate("Ταβέρνα ο Γιώργος")).contains("Taverna o Giorgos");
    }

    @Test
    void ohne_feststehende_lesung_bleibt_der_name() {
        assertThat(translator.translate("金城楼")).as("lieber kein Name als ein falscher").isEmpty();
    }

    @Test
    void lesbare_und_leere_namen_brauchen_keine_anfrage() {
        assertThat(translator.translate("Café de Flore")).isEmpty();
        assertThat(translator.translate("護国神社 Gokoku-jinja")).isEmpty();
        assertThat(translator.translate("  ")).isEmpty();
        assertThat(translator.translate(null)).isEmpty();
        assertThat(translator.translate("ア".repeat(201))).isEmpty();
        assertThat(names.asked).isZero();
    }

    @Test
    void ausfall_von_wikidata_haelt_nichts_auf() {
        names.down = true;
        assertThat(translator.translate("ばがぼんど")).contains("Bagabondo");
        assertThat(translator.translate("金城楼")).isEmpty();

        names.down = false;
        names.slow = true;
        names.known = "zu spät";
        translator.waitFor(Duration.ofMillis(50));
        assertThat(translator.translate("ばがぼんど")).contains("Bagabondo");
        names.go.countDown();
    }
}
