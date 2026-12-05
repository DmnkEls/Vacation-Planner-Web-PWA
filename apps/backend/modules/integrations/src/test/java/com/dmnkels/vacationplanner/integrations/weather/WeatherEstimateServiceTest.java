package com.dmnkels.vacationplanner.integrations.weather;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Schätzung aus Vorjahren (#130): Stichproben ±3 Tage über 3 Jahre, Regen als Anteil, häufigste Wetterlage. */
class WeatherEstimateServiceTest {

    static final LocalDate DAY = LocalDate.of(2027, 7, 10);

    @Test
    void mitteltUeberAlleStichprobenUndZaehltRegentage() {
        Map<LocalDate, WeatherEstimateService.Measured> daily = new HashMap<>();
        Map<LocalDate, WeatherEstimateService.PartAcc[]> hourly = new HashMap<>();
        int i = 0;
        for (int back = 1; back <= 3; back++) {
            for (int k = -3; k <= 3; k++) {
                LocalDate s = DAY.plusDays(k).minusYears(back);
                boolean rain = i % 7 == 0; // 3 von 21 Stichproben mit Regen
                daily.put(s, new WeatherEstimateService.Measured(30.0, 20.0, rain ? 5.0 : 0.0, rain ? 61 : 1));
                WeatherEstimateService.PartAcc[] parts = {new WeatherEstimateService.PartAcc(), new WeatherEstimateService.PartAcc(), new WeatherEstimateService.PartAcc()};
                parts[0].tempSum = 22; parts[0].tempN = 1; parts[0].maxCode = 0;
                parts[1].tempSum = 29; parts[1].tempN = 1; parts[1].maxCode = rain ? 80 : 2; parts[1].precipitation = rain ? 3 : 0;
                parts[2].tempSum = 24; parts[2].tempN = 1; parts[2].maxCode = 1;
                hourly.put(s, parts);
                i++;
            }
        }
        daily.put(DAY.minusYears(9), new WeatherEstimateService.Measured(99.0, 99.0, 99.0, 95)); // nicht im Fenster

        WeatherEstimateService.EstimateDay e = WeatherEstimateService.estimate(DAY, daily, hourly);

        assertThat(e.maxTempC()).isEqualTo(30.0);
        assertThat(e.minTempC()).isEqualTo(20.0);
        assertThat(e.rainShare()).isEqualTo(14); // 3/21
        assertThat(e.code()).as("häufigste Wetterlage: heiter").isEqualTo(2);
        assertThat(e.samples()).isEqualTo(21);
        assertThat(e.parts()).extracting(DailyForecastService.Part::part).containsExactly("MORNING", "MIDDAY", "EVENING");
        assertThat(e.parts().get(1)).isEqualTo(new DailyForecastService.Part("MIDDAY", 29.0, 2, 14));
        assertThat(e.parts().get(0).code()).isEqualTo(0);
    }

    @Test
    void ohneDatenBleibtDerTagLeerUndGruppenStimmen() {
        WeatherEstimateService.EstimateDay e = WeatherEstimateService.estimate(DAY, Map.of(), Map.of());
        assertThat(e.maxTempC()).isNull();
        assertThat(e.rainShare()).isNull();
        assertThat(e.parts()).isEmpty();
        assertThat(WeatherEstimateService.category(63)).isEqualTo(61);
        assertThat(WeatherEstimateService.category(96)).isEqualTo(95);
        assertThat(WeatherEstimateService.category(48)).isEqualTo(45);
    }

    @Test
    void zeitraumWirdGeprueft() {
        WeatherEstimateService service = new WeatherEstimateService(null, null, java.time.Clock.systemUTC());
        assertThatThrownBy(() -> service.estimates(10, 10, DAY, DAY.minusDays(1))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.estimates(10, 10, DAY, DAY.plusDays(70))).isInstanceOf(IllegalArgumentException.class);
    }
}
