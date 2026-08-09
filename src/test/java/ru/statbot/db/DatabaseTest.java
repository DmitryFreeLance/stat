package ru.statbot.db;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.statbot.model.Metrics;
import ru.statbot.model.Session;

import java.nio.file.Path;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DatabaseTest {
    @TempDir
    Path directory;

    @Test
    void initializesAndPersistsSessionAndReport() throws Exception {
        Database database = new Database(directory.resolve("bot.db"));
        database.initialize();

        long chatId = 42L;
        LocalDate from = LocalDate.of(2026, 1, 1);
        database.saveSession(chatId, new Session(Session.State.WAITING_TO, "instagram", from));
        assertEquals(from, database.getSession(chatId).dateFrom());

        database.saveReport(chatId, "Instagram", from, from.plusDays(2),
                new Metrics(1, 10, 3, 2, 1, 0));
        assertEquals(1, database.recentReports(chatId, 5).size());
    }
}
