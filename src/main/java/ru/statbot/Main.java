package ru.statbot;

import com.fasterxml.jackson.databind.ObjectMapper;
import ru.statbot.db.Database;
import ru.statbot.instagram.InstagramAnalyticsProvider;
import ru.statbot.telegram.StatsBot;
import ru.statbot.telegram.TelegramApi;

import java.net.http.HttpClient;
import java.time.Duration;

public final class Main {
    private Main() {}

    public static void main(String[] args) throws Exception {
        Config config = Config.fromEnvironment();
        ObjectMapper json = new ObjectMapper();
        HttpClient http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();

        Database database = new Database(config.sqlitePath());
        database.initialize();
        TelegramApi telegram = new TelegramApi(http, json, config.telegramToken());
        InstagramAnalyticsProvider instagram = new InstagramAnalyticsProvider(http, json, config);
        StatsBot bot = new StatsBot(config, telegram, database, instagram);

        Runtime.getRuntime().addShutdownHook(new Thread(bot::stop));
        bot.run();
    }
}
