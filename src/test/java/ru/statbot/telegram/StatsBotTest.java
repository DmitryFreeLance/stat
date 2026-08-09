package ru.statbot.telegram;

import org.junit.jupiter.api.Test;
import ru.statbot.model.Metrics;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertTrue;

class StatsBotTest {
    @Test
    void formatsCompleteReport() {
        String report = StatsBot.formatReport("Instagram", LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 31), new Metrics(3, 100, 20, 4, 2, 0));
        assertTrue(report.contains("Просмотров: 100"));
        assertTrue(report.contains("Репостов / отправок: 2"));
    }
}
