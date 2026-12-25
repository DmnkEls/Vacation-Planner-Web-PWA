package com.dmnkels.vacationplanner.integrations.names;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class RomanizerTest {

    @ParameterizedTest
    @CsvSource({"たちこま,Tachikoma", "ばがぼんど,Bagabondo", "ココクル,Kokokuru", "ルーパリ,Rūpari", "マクリハニッシュ,Makurihanisshu", "キャンピーバー,Kyanpībā",
            "カフェ・アプレミディ,Kafe Apuremidi", "とうきょう,Tōkyō", "まっちゃ,Matcha", "しんいち,Shin'ichi", "ジャズ ヴィレッジ,Jazu Virejji", "ウィーン,Wīn",
            "ひつじや 2,Hitsujiya 2", "パーティー,Pātī", "おおさか,Ōsaka", "ちょこっと,Chokotto", "ふぁみま Fresh,Famima Fresh"})
    void japanischeSilbenschrift(String name, String expected) {
        assertThat(Romanizer.romanize(name)).contains(expected);
    }

    @ParameterizedTest
    @CsvSource({"Ταβέρνα ο Γιώργος,Taverna o Giorgos", "ΤΟ ΚΟΥΤΟΥΚΙ,TO KOUTOUKI", "Μπακαλιαράκια,Bakaliarakia", "Αυγό και Ευχή,Avgo kai Efchi", "Λευκός Πύργος,Lefkos Pyrgos",
            "Αγγελική,Angeliki", "Ψαροταβέρνα,Psarotaverna"})
    void griechisch(String name, String expected) {
        assertThat(Romanizer.romanize(name)).contains(expected);
    }

    @ParameterizedTest
    @CsvSource({"Механа Чевермето,Mehana Chevermeto", "Площад Възраждане,Ploshtad Vazrazhdane", "Красная площадь,Krasnaya ploshchad", "Кафе Хорошее место,Kafe Horoshee mesto",
            "Санкт-Петербург,Sankt-Peterburg", "Рыбный рынок „Хутор“,Rybnyy rynok „Khutor“", "Кафана Љубић,Kafana Ljubić", "Львів,Lviv"})
    void kyrillisch(String name, String expected) {
        assertThat(Romanizer.romanize(name)).contains(expected);
    }

    @ParameterizedTest
    @CsvSource({"하늘공원,Haneulgongwon", "광장시장,Gwangjangsijang", "먹이,Meogi", "별라면 2호점,Byeollamyeon 2hojeom", "თბილისი,Tbilisi", "ხინკალი,Khinkali"})
    void koreanischUndGeorgisch(String name, String expected) {
        assertThat(Romanizer.romanize(name)).contains(expected);
    }

    @Test
    void ohneFesteLesungGibtEsNichts() {
        assertThat(Romanizer.romanize("金城楼")).as("chinesische Zeichen haben mehrere Lesungen").isEmpty();
        assertThat(Romanizer.romanize("はなの舞い")).isEmpty();
        assertThat(Romanizer.romanize("ร้านอาหาร")).as("Thai").isEmpty();
        assertThat(Romanizer.romanize("مقهى")).as("im Arabischen fehlen die kurzen Vokale").isEmpty();
        assertThat(Romanizer.romanize("Café Central")).as("schon lateinisch").isEmpty();
    }
}
