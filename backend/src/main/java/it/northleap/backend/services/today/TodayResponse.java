package it.northleap.backend.services.today;

import java.time.LocalDate;
import java.util.List;

// money e firstSteps sono null quando non spettano a chi chiede. canCreate: i tipi per cui offrire un pulsante "nuovo"
public record TodayResponse(
        LocalDate date,
        String greetingName,
        List<TodayBlock> blocks,
        TodayMoney money,
        List<Step> firstSteps,
        List<String> canCreate
) {
    public record Step(String key, boolean done, String route) {
    }
}
