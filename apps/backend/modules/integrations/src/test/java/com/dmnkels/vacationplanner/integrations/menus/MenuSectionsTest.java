package com.dmnkels.vacationplanner.integrations.menus;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Rubriken aus den Überschriften einer Karte (#111). */
class MenuSectionsTest {

    @ParameterizedTest
    @CsvSource(delimiter = ';', textBlock = """
            PARA COMEÇAR;Vorspeise
            À partager;Vorspeise
            OUTRAS ENTRADAS;Vorspeise
            酒の肴;Vorspeise
            ENTRANTES FRÍOS;Vorspeise
            Visgerechten & Zeevruchten;Hauptgericht
            Groenten gerechten;
            Pâtes (penne sans gluten possibles);Hauptgericht
            CARNE DE VACA | BEEF;Hauptgericht
            PATO | DUCK;Hauptgericht
            辛味パスタメニュー;
            定食メニュー;Hauptgericht
            PARA ACOMPANHAR;Beilage
            Bijgerechten;Beilage
            ☆トッピング☆;Beilage
            Nagerechten;Dessert
            REFRESCOS / FRISDRANK;Getraenk
            CERVEZAS / BIER ( FLES );Getraenk
            LICORES / STERKE DRANK;Getraenk
            Vins au verre;Getraenk
            Rhums, cachaças et tequilas;Getraenk
            Cognac et eaux-de-vie;Getraenk
            GINEBRAS (El refresco se paga a parte);Getraenk
            ノンアルコール;Getraenk
            """)
    void ueberschriftenVielerSprachen(String heading, String section) {
        assertThat(MenuSections.heading(heading, true)).isEqualTo(section);
    }

    @Test
    void gerichteSindKeineRubrik() {
        for (String dish : new String[] {"Pato", "Arroz de marisco", "Pizza Diavola", "CHICKEN SOUP", "Sopa de tomate", "OTROS PLATOS", "De la mer"}) {
            assertThat(MenuSections.heading(dish, true)).as(dish).isNull();
        }
    }
}
