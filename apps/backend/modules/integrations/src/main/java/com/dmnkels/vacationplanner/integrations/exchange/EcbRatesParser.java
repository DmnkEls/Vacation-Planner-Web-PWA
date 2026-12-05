package com.dmnkels.vacationplanner.integrations.exchange;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/**
 * Liest die Tageskurse der EZB ({@code eurofxref-daily.xml}): {@code <Cube time="…"><Cube currency="JPY" rate="…"/>…}.
 * DTDs und externe Entitäten sind abgeschaltet – die Datei kommt aus dem Netz.
 */
final class EcbRatesParser {

    private EcbRatesParser() {
    }

    static EcbRates parse(String xml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setExpandEntityReferences(false);
            factory.setNamespaceAware(true);
            Document doc = factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            NodeList cubes = doc.getElementsByTagNameNS("*", "Cube");
            LocalDate date = null;
            Map<String, BigDecimal> rates = new HashMap<>();
            for (int i = 0; i < cubes.getLength(); i++) {
                Element cube = (Element) cubes.item(i);
                if (cube.hasAttribute("time") && date == null) {
                    date = LocalDate.parse(cube.getAttribute("time"));
                }
                if (cube.hasAttribute("currency") && cube.hasAttribute("rate")) {
                    BigDecimal rate = new BigDecimal(cube.getAttribute("rate"));
                    if (rate.signum() > 0) {
                        rates.put(cube.getAttribute("currency"), rate);
                    }
                }
            }
            if (date == null || rates.isEmpty()) {
                throw new IllegalStateException("EZB-Antwort ohne Datum oder ohne Kurse");
            }
            return new EcbRates(date, rates);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("EZB-Antwort nicht lesbar: " + e.getMessage(), e);
        }
    }
}
