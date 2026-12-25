package com.dmnkels.vacationplanner.integrations.names;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Umschrift nach festen Tabellen, wo jedes Zeichen einen Laut hat: japanische Silbenschrift (Hepburn), Koreanisch,
 * Griechisch (ELOT 743), Kyrillisch und Georgisch. „たちこま“ wird immer „Tachikoma“. Chinesische Zeichen, Arabisch,
 * Hebräisch und Thai gehen so nicht: Ihre Lesung steht nicht vollständig da.
 */
final class Romanizer {

    private static final String KANA = "あaいiうuえeおo かkaきkiくkuけkeこko がgaぎgiぐguげgeごgo さsaしshiすsuせseそso ざzaじjiずzuぜzeぞzo たtaちchiつtsuてteとto "
            + "だdaぢjiづzuでdeどdo なnaにniぬnuねneのno はhaひhiふfuへheほho ばbaびbiぶbuべbeぼbo ぱpaぴpiぷpuぺpeぽpo まmaみmiむmuめmeもmo やyaゆyuよyo "
            + "らraりriるruれreろro わwaゐiゑeをoんn ゔvu ぁaぃiぅuぇeぉo ゃyaゅyuょyoゎwa ゕkaゖga";
    private static final String GREEK = "αaβvγgδdεeζzηiθthιiκkλlμmνnξxοoπpρrσsςsτtυyφfχchψpsωo ϊiϋy";
    private static final String CYRILLIC = "аaбbвvгgдdеeжzhзzиiйyкkлlмmнnоoпpрrсsтtуuфfхhцtsчchшshщshtъaыyэeюyuяyaёyo іiїyiєyeґgјjљljњnjћćђđџdžѓgjќkjѕdzўw";
    /** So klingen х, щ und ъ im Russischen und Ukrainischen, sonst wie im Bulgarischen. */
    private static final String EASTERN = "хkhщshch";
    private static final String GEORGIAN = "აaბbგgდdეeვvზzთtიiკkლlმmნnოoპpჟzhრrსsტtუuფpქkღghყqშshჩchცtsძdzწtsჭchხkhჯjჰh";
    private static final Map<Character, String> SOUNDS = new HashMap<>();
    private static final Map<Character, String> EASTERN_SOUNDS = new HashMap<>(Map.of('ъ', ""));

    private static final String[] INITIALS = "g kk n d tt r m b pp s ss - j jj ch k t p h".split(" ");
    private static final String[] MEDIALS = "a ae ya yae eo e yeo ye o wa wae oe yo u wo we wi yu eu ui i".split(" ");
    private static final String[] FINALS = "- k k k n n n t l k m l l l p l m p p t t ng t t k t p t".split(" ");
    /** Vor einem Vokal gehört der letzte Laut zur nächsten Silbe: „한옥“ → „hanok“, „먹이“ → „meogi“. */
    private static final String[] LINKED = "- g kk gs n nj n d r lg lm lb ls lt lp r m b bs s ss ng j ch k t p -".split(" ");
    private static final int RIEUL_FINAL = 8;
    private static final int RIEUL_INITIAL = 5;
    private static final int SILENT_INITIAL = 11;

    private static final String VOWELS = "aeiou";
    private static final String SMALL = "ぁぃぅぇぉゃゅょゎ";
    private static final Pattern WORD = Pattern.compile("\\p{L}[\\p{L}\\p{M}]*");
    private static final Pattern JAPANESE = Pattern.compile("[ぁ-ゖ]");
    private static final Pattern RUSSIAN_OR_UKRAINIAN = Pattern.compile("[ыэёіїє]|ь(?!о)");

    static {
        for (String table : new String[] {KANA, GREEK, CYRILLIC, GEORGIAN}) {
            fill(SOUNDS, table);
        }
        fill(EASTERN_SOUNDS, EASTERN);
        SOUNDS.put('ь', "");
    }

    private Romanizer() {
    }

    private static void fill(Map<Character, String> sounds, String table) {
        Matcher m = Pattern.compile("(\\P{IsLatin})(\\p{IsLatin}+)").matcher(table);
        while (m.find()) {
            sounds.put(m.group(1).charAt(0), m.group(2));
        }
    }

    /** Leer, wenn der Name schon lateinisch ist oder Zeichen ohne feste Umschrift enthält. */
    static Optional<String> romanize(String name) {
        String text = Normalizer.normalize(name, Normalizer.Form.NFKC).replace('・', ' ').codePoints()
                .map(c -> c >= 'ァ' && c <= 'ヶ' ? c - 'ァ' + 'ぁ' : c) // Katakana und Hiragana sind dieselben Laute
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
        boolean eastern = RUSSIAN_OR_UKRAINIAN.matcher(text.toLowerCase(Locale.ROOT)).find();
        String result = Normalizer.normalize(WORD.matcher(text).replaceAll(m -> Matcher.quoteReplacement(
                word(m.group(), eastern, m.start() > 0 && Character.isDigit(text.charAt(m.start() - 1))))), Normalizer.Form.NFC);
        return result.equals(text) || !WikidataNames.readable(result) ? Optional.empty() : Optional.of(result.replaceAll("\\s+", " ").trim());
    }

    private static String word(String word, boolean eastern, boolean afterDigit) {
        String lower = word.toLowerCase(Locale.ROOT);
        String sound = JAPANESE.matcher(word).find() ? kana(word) : letters(greek(hangul(lower)), eastern);
        if (sound.equals(lower)) {
            return word; // schon lateinisch
        }
        boolean shouted = word.length() > 1 && word.equals(word.toUpperCase(Locale.ROOT)) && !word.equals(lower);
        // Japanische, koreanische und georgische Schrift kennt keine großen Buchstaben
        boolean small = afterDigit || Character.isLowerCase(word.charAt(0)) && !GEORGIAN.contains(word.substring(0, 1));
        return shouted ? sound.toUpperCase(Locale.ROOT) : small || sound.isEmpty() ? sound : sound.substring(0, 1).toUpperCase(Locale.ROOT) + sound.substring(1);
    }

    private static String letters(String word, boolean eastern) {
        StringBuilder out = new StringBuilder();
        for (char c : word.toCharArray()) {
            String sound = eastern ? EASTERN_SOUNDS.getOrDefault(c, SOUNDS.get(c)) : SOUNDS.get(c);
            out.append(sound == null ? String.valueOf(c) : sound);
        }
        return out.toString();
    }

    /** Buchstabenpaare, die zusammen anders klingen: „ου“ ist „ou“, „μπ“ am Anfang „b“, „ευ“ je nach Nachbar „ev“ oder „ef“. */
    private static String greek(String word) {
        String plain = word;
        String accents = "άέήίόύώΐΰ";
        for (int i = 0; i < accents.length(); i++) {
            plain = plain.replace(accents.charAt(i), "αεηιουωϊϋ".charAt(i));
        }
        return plain.replace("ου", "ou").replaceAll("^μπ", "b").replace("γγ", "ng")
                .replaceAll("([αεη])υ(?=[αεηιοωβγδζλμνρ])", "$1v").replaceAll("([αεη])υ", "$1f");
    }

    private static String hangul(String word) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < word.length(); i++) {
            int syllable = syllable(word, i);
            if (syllable < 0) {
                out.append(word.charAt(i));
                continue;
            }
            int next = syllable(word, i + 1);
            int before = i > 0 ? syllable(word, i - 1) : -1;
            int initial = syllable / 588;
            int last = syllable % 28;
            boolean doubled = initial == RIEUL_INITIAL && before >= 0 && before % 28 == RIEUL_FINAL;
            boolean linked = next >= 0 && next / 588 == SILENT_INITIAL;
            out.append(doubled ? "l" : INITIALS[initial]).append(MEDIALS[syllable % 588 / 28]).append(linked ? LINKED[last] : FINALS[last]);
        }
        return out.toString().replace("-", "");
    }

    private static int syllable(String word, int at) {
        return at < word.length() && word.charAt(at) >= '가' && word.charAt(at) <= '힣' ? word.charAt(at) - '가' : -1;
    }

    private static String kana(String kana) {
        StringBuilder out = new StringBuilder();
        boolean doubled = false;
        for (int i = 0; i < kana.length(); i++) {
            char c = kana.charAt(i);
            String sound = SOUNDS.get(c);
            if (c == 'っ') {
                doubled = true;
                continue;
            }
            if (c == 'ー') {
                lengthen(out);
                continue;
            }
            if (sound == null) {
                out.append(c);
                continue;
            }
            char last = out.isEmpty() ? ' ' : out.charAt(out.length() - 1);
            if (SMALL.indexOf(c) >= 0 && i > 0 && VOWELS.indexOf(last) >= 0) {
                small(out, kana.charAt(i - 1), sound);
                continue;
            }
            if (doubled && VOWELS.indexOf(sound.charAt(0)) < 0) {
                out.append(sound.startsWith("ch") ? 't' : sound.charAt(0)); // „まっちゃ“ → „matcha“
            }
            doubled = false;
            if (i > 0 && kana.charAt(i - 1) == 'ん' && "aeiouy".indexOf(sound.charAt(0)) >= 0) {
                out.append('\''); // „しんいち“ → „Shin'ichi“
            }
            if (c == 'う' && (last == 'o' || last == 'u') || c == 'お' && last == 'o' || c == 'あ' && last == 'a') {
                lengthen(out); // „とうきょう“ → „Tōkyō“
                continue;
            }
            out.append(sound);
        }
        return out.toString();
    }

    /** Ein kleines Zeichen verschmilzt mit der Silbe davor: „きゃ“ kya, „しゃ“ sha, „ふぁ“ fa, „てぃ“ ti, „うぃ“ wi. */
    private static void small(StringBuilder out, char before, String sound) {
        out.setLength(out.length() - 1);
        String front = SOUNDS.getOrDefault(before, "");
        if (before == 'う') {
            out.append('w');
        }
        boolean hissing = front.startsWith("sh") || front.startsWith("ch") || front.startsWith("j");
        out.append(hissing && sound.startsWith("y") ? sound.substring(1) : sound);
    }

    /** Langer Vokal: Strich über den letzten Buchstaben. */
    private static void lengthen(StringBuilder out) {
        if (!out.isEmpty() && VOWELS.indexOf(out.charAt(out.length() - 1)) >= 0) {
            out.append('\u0304');
        }
    }
}
