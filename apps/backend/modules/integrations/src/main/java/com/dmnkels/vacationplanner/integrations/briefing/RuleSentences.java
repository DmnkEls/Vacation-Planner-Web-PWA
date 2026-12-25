package com.dmnkels.vacationplanner.integrations.briefing;

import com.dmnkels.vacationplanner.integrations.Sentences;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sucht im deutschen Wikivoyage-Artikel eines Landes die Sätze, die eine Verhaltensregel nennen und für sich allein
 * verständlich sind (#113). Sie werden wörtlich gezeigt; Sätze mit Zahlen oder Bezug auf den Satz davor fallen weg.
 */
final class RuleSentences {

    static final int MAX = 30;

    private static final Pattern HEADING = Pattern.compile("^(={2,5})\\s*(.+?)\\s*\\1\\s*$", Pattern.MULTILINE);
    private static final Pattern CHAPTER = Pattern.compile("(?i)respekt|verhalten|anstand|sitten|benimm|(?<!verkehrs)(?<!zoll)regeln");
    /** Gilt nur in dieser Zeit oder für einen Teil der Reisenden – das sieht man einem einzelnen Satz daraus nicht an. */
    private static final Pattern ONLY_SOME = Pattern.compile("(?i)ramadan|fastenmonat|frauen|belästigung");
    /** Daran erkennt man eine Regel: Gebot, Verbot oder Umgangsform. */
    private static final Pattern RULE = words("sollten?|muss|müssen|darf|dürfen|verboten|verbieten|untersagt|nicht erlaubt|nicht gestattet|tabu|todsünde|no-go|"
            + "unhöflich\\w*|beleidig\\w*|unrein|strafbar|vermeide\\w*|vermieden|(?<!als )erwartet|respektlos\\w*|verpönt|anstößig\\w*|unschicklich|unüblich|üblich|gilt als|gelten als|"
            + "angebracht|zurückhalt\\w*|bedeckt|niemals|keinesfalls|auf keinen fall|ungern|wert auf|achten sie|verlangt|empfiehlt|ausziehen|ausgezogen|zum guten ton");
    /** Satzanfänge, die auf den Satz davor verweisen oder nur eine Bemerkung einleiten. */
    private static final Pattern REFERS_BACK = Pattern.compile("(?U)^(?:Des [Ww]eiteren|Zum (?:einen|anderen)|Eine entsprechende|Der Mann|Zu diese[mrn]|Falls (?:das|dies)|"
            + "Wenn (?:das|dies|überhaupt)|Ist (?:das|dies)|Das|Dass|Dies|Diese[rsnm]?|Dazu|Dabei|Damit|Deshalb|Deswegen|Daher|Darum|Dann|Dort|Dafür|Danach|Darauf|"
            + "Darüber|Davon|Hier|Hierbei|Hierfür|Er|Ihre?|Ihn|Ihnen|Allerdings|Ansonsten|Aber|Außerdem|Ebenso|Solche|Jedoch|Zudem|Also|Andernfalls|Anders|Anderenfalls|"
            + "Letztere|Erstere|Beide|Trotzdem|Dennoch|Gleiches|So|Ausnahme|Oft|Insbesondere|Lediglich|Auch|Selbst|Weiterhin|Ferner|Sie|Es (?:gibt|kann)|Aus dem gleichen|"
            + "Aus diesem|Entsprechend|In diesem|Bei diesen|Im schlimmsten|Nichtsdestotrotz|Eigentlich|Theoretisch|Keineswegs|Unter anderem|Je weiter|Für sie|Umgekehrt|"
            + "Generell sind|Vielleicht|Nicht gestattet, aber)\\b");
    /** Wörter mitten im Satz, die ohne den Satz davor nichts sagen, und persönliche Berichte. */
    private static final Pattern DANGLING = words("jedoch|daher|deshalb|dadurch|hingegen|letztere\\w*|erstere\\w*|gilt das|diese[rnms]?|sowieso|ohnehin|dafür|dagegen|darin|"
            + "weiterhin|ebenfalls|dasselbe|deren|dessen|solche[nrsm]?|erstes|mir|mich|ich|meine?[nrsm]?|man es|ist es auch|gelten sie|hilfsbereit|ein(?:e[mnrs]?)? ähnlich\\w*|"
            + "wird es (?:eher|meist|oft|noch|nicht mehr)|entsprechend vorsichtig|was für alle|es als \\w+\\.$");
    private static final Pattern THIS = Pattern.compile("(?U)^[^,;:]*\\bdies\\b");

    private RuleSentences() {
    }

    /** Höchstens {@value #MAX} Sätze in der Reihenfolge des Artikels. */
    static List<String> of(String article) {
        Set<String> out = new LinkedHashSet<>();
        for (String sentence : Sentences.of(chapters(article))) {
            if (out.size() < MAX && standsAlone(sentence) && RULE.matcher(sentence).find()) {
                out.add(sentence);
            }
        }
        return List.copyOf(out);
    }

    static boolean standsAlone(String s) {
        return s.length() >= 40 && s.length() <= 230 && !s.matches(".*\\d.*") && s.matches(".*[.!][\"“”)]?")
                && s.chars().filter(c -> c == '(').count() == s.chars().filter(c -> c == ')').count()
                && !REFERS_BACK.matcher(s).find() && !DANGLING.matcher(s).find() && !THIS.matcher(s).find();
    }

    /** Text der passenden Abschnitte mit den Unterabschnitten, die für alle gelten, ohne Überschriften. */
    private static String chapters(String article) {
        StringBuilder out = new StringBuilder();
        Matcher m = HEADING.matcher(article);
        int level = 0; // Ebene des Abschnitts, der gerade mitgenommen wird; 0 = keiner
        int skipped = 0; // Ebene eines Abschnitts darin, der nur für manche gilt
        int from = 0;
        while (m.find()) {
            if (level > 0 && skipped == 0) {
                out.append(article, from, m.start()).append('\n');
            }
            int here = m.group(1).length();
            if (skipped == 0 || here <= skipped) {
                skipped = ONLY_SOME.matcher(m.group(2)).find() ? here : 0;
            }
            if (level == 0 || here <= level) {
                level = CHAPTER.matcher(m.group(2)).find() ? here : 0;
            }
            from = m.end();
        }
        return level > 0 && skipped == 0 ? out.append(article.substring(from)).toString() : out.toString();
    }

    private static Pattern words(String options) {
        return Pattern.compile("(?iu)(?<!\\p{L})(?:" + options.replace("\\w", "\\p{L}") + ")(?!\\p{L})");
    }
}
