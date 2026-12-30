package app.crm.entities;

import org.junit.jupiter.api.Test;
import org.springframework.scheduling.support.CronExpression;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WorkflowCronTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    @Test
    void acceptsTheLastDayOfTheMonthAndFindsItInShortMonths() {
        CronExpression cron = WorkflowCron.parse(Map.of("cron", "0 7 L * *"));

        assertThat(cron.next(ZonedDateTime.of(2026, 1, 31, 8, 0, 0, 0, ROME)))
                .isEqualTo(ZonedDateTime.of(2026, 2, 28, 7, 0, 0, 0, ROME));
        assertThat(cron.next(ZonedDateTime.of(2026, 2, 28, 8, 0, 0, 0, ROME)))
                .isEqualTo(ZonedDateTime.of(2026, 3, 31, 7, 0, 0, 0, ROME));
    }

    @Test
    void skipsShortMonthsForDaysPastTheEnd() {
        CronExpression cron = WorkflowCron.parse(Map.of("cron", "0 7 31 * *"));

        assertThat(cron.next(ZonedDateTime.of(2026, 3, 31, 8, 0, 0, 0, ROME)))
                .isEqualTo(ZonedDateTime.of(2026, 5, 31, 7, 0, 0, 0, ROME));
    }
}
