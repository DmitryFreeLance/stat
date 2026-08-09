package ru.statbot.telegram;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.statbot.Config;
import ru.statbot.db.Database;
import ru.statbot.instagram.AnalyticsException;
import ru.statbot.instagram.InstagramAnalyticsProvider;
import ru.statbot.model.Metrics;
import ru.statbot.model.Session;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class StatsBot {
    private static final Logger log = LoggerFactory.getLogger(StatsBot.class);
    private final Config config;
    private final TelegramApi telegram;
    private final Database database;
    private final InstagramAnalyticsProvider instagram;
    private final InlineKeyboards keyboards;
    private final ExecutorService reports = Executors.newVirtualThreadPerTaskExecutor();
    private volatile boolean running = true;

    public StatsBot(Config config, TelegramApi telegram, Database database,
                    InstagramAnalyticsProvider instagram) {
        this.config = config;
        this.telegram = telegram;
        this.database = database;
        this.instagram = instagram;
        this.keyboards = new InlineKeyboards(telegram.json());
    }

    public void run() {
        long offset = 0;
        log.info("Bot started in long polling mode");
        while (running) {
            try {
                ArrayNode updates = telegram.getUpdates(offset);
                for (JsonNode update : updates) {
                    offset = Math.max(offset, update.path("update_id").asLong() + 1);
                    try {
                        handle(update);
                    } catch (Exception e) {
                        log.error("Update handling failed: {}", e.getMessage());
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                log.error("Long polling error: {}", e.getMessage());
                try { Thread.sleep(2_000); } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
    }

    public void stop() {
        running = false;
        reports.shutdown();
    }

    private void handle(JsonNode update) throws Exception {
        if (update.has("callback_query")) {
            handleCallback(update.path("callback_query"));
        } else if (update.has("message")) {
            handleMessage(update.path("message"));
        }
    }

    private void handleMessage(JsonNode message) throws Exception {
        long chatId = message.path("chat").path("id").asLong();
        long userId = message.path("from").path("id").asLong();
        if (!config.userAllowed(userId)) {
            telegram.sendMessage(chatId, "Доступ к боту запрещён.", null);
            return;
        }
        database.saveSession(chatId, Session.idle());
        telegram.sendMessage(chatId,
                "Бот статистики соцсетей\n\nВсе действия выполняются кнопками ниже.", keyboards.main());
    }

    private void handleCallback(JsonNode callback) throws Exception {
        String callbackId = callback.path("id").asText();
        String data = callback.path("data").asText();
        long userId = callback.path("from").path("id").asLong();
        long chatId = callback.path("message").path("chat").path("id").asLong();
        if (!config.userAllowed(userId)) {
            telegram.answerCallback(callbackId, "Доступ запрещён", true);
            return;
        }

        if (data.equals("noop")) {
            telegram.answerCallback(callbackId, "", false);
        } else if (data.equals("menu:main")) {
            database.saveSession(chatId, Session.idle());
            telegram.answerCallback(callbackId, "", false);
            telegram.sendMessage(chatId, "Главное меню", keyboards.main());
        } else if (data.equals("menu:stats")) {
            database.saveSession(chatId, Session.idle());
            telegram.answerCallback(callbackId, "", false);
            telegram.sendMessage(chatId, "Выберите социальную сеть:", keyboards.networks());
        } else if (data.equals("menu:history")) {
            telegram.answerCallback(callbackId, "", false);
            showHistory(chatId);
        } else if (data.equals("network:future")) {
            telegram.answerCallback(callbackId, "Эта интеграция будет добавлена позже", true);
        } else if (data.equals("network:instagram")) {
            if (!config.instagramConfigured()) {
                telegram.answerCallback(callbackId, "Instagram ещё не настроен на сервере", true);
                return;
            }
            database.saveSession(chatId, new Session(Session.State.WAITING_FROM, "instagram", null));
            telegram.answerCallback(callbackId, "", false);
            telegram.sendMessage(chatId, "Выберите дату начала периода:",
                    keyboards.calendar("from", YearMonth.now(config.reportZone())));
        } else if (data.startsWith("cal:")) {
            showCalendar(chatId, callbackId, data);
        } else if (data.startsWith("date:")) {
            selectDate(chatId, callbackId, data);
        } else {
            telegram.answerCallback(callbackId, "Неизвестное действие", true);
        }
    }

    private void showCalendar(long chatId, String callbackId, String data) throws Exception {
        String[] parts = data.split(":", 3);
        if (parts.length != 3 || !(parts[1].equals("from") || parts[1].equals("to"))) {
            telegram.answerCallback(callbackId, "Некорректный календарь", true);
            return;
        }
        try {
            YearMonth month = YearMonth.parse(parts[2]);
            telegram.answerCallback(callbackId, "", false);
            telegram.sendMessage(chatId, "Выберите дату " + (parts[1].equals("from") ? "начала:" : "окончания:"),
                    keyboards.calendar(parts[1], month));
        } catch (DateTimeParseException e) {
            telegram.answerCallback(callbackId, "Некорректный месяц", true);
        }
    }

    private void selectDate(long chatId, String callbackId, String data) throws Exception {
        String[] parts = data.split(":", 3);
        if (parts.length != 3) {
            telegram.answerCallback(callbackId, "Некорректная дата", true);
            return;
        }
        LocalDate selected;
        try {
            selected = LocalDate.parse(parts[2]);
        } catch (DateTimeParseException e) {
            telegram.answerCallback(callbackId, "Некорректная дата", true);
            return;
        }
        Session session = database.getSession(chatId);
        if (parts[1].equals("from") && session.state() == Session.State.WAITING_FROM) {
            database.saveSession(chatId, new Session(Session.State.WAITING_TO, "instagram", selected));
            telegram.answerCallback(callbackId, "Начало: " + selected, false);
            telegram.sendMessage(chatId, "Начало: " + selected + "\nТеперь выберите дату окончания:",
                    keyboards.calendar("to", YearMonth.from(selected)));
            return;
        }
        if (parts[1].equals("to") && session.state() == Session.State.WAITING_TO && session.dateFrom() != null) {
            if (selected.isBefore(session.dateFrom())) {
                telegram.answerCallback(callbackId, "Дата окончания раньше даты начала", true);
                return;
            }
            LocalDate from = session.dateFrom();
            database.saveSession(chatId, Session.idle());
            telegram.answerCallback(callbackId, "Отчёт запущен", false);
            telegram.sendMessage(chatId, "Собираю статистику Instagram за " + from + " — " + selected + "…", null);
            reports.submit(() -> buildReport(chatId, from, selected));
            return;
        }
        telegram.answerCallback(callbackId, "Этот календарь уже неактивен. Начните новый отчёт.", true);
    }

    private void buildReport(long chatId, LocalDate from, LocalDate to) {
        try {
            Metrics metrics = instagram.collect(from, to);
            database.saveReport(chatId, "Instagram", from, to, metrics);
            String text = formatReport("Instagram", from, to, metrics);
            telegram.sendMessage(chatId, text, keyboards.afterReport());
        } catch (AnalyticsException e) {
            safeSend(chatId, "Не удалось собрать статистику: " + e.getMessage(), keyboards.afterReport());
        } catch (Exception e) {
            log.error("Report failed: {}", e.getMessage());
            safeSend(chatId, "Не удалось сохранить или отправить отчёт. Попробуйте позже.", keyboards.afterReport());
        }
    }

    private void showHistory(long chatId) throws SQLException, IOException, InterruptedException {
        List<Database.ReportRow> rows = database.recentReports(chatId, 5);
        if (rows.isEmpty()) {
            telegram.sendMessage(chatId, "История отчётов пока пуста.", keyboards.main());
            return;
        }
        StringBuilder text = new StringBuilder("Последние отчёты:\n");
        for (Database.ReportRow row : rows) {
            text.append("\n").append(row.network()).append(" · ").append(row.from()).append(" — ").append(row.to())
                    .append("\nПубликаций: ").append(row.posts()).append(", просмотров: ").append(row.views())
                    .append(", лайков: ").append(row.likes()).append(", комментариев: ").append(row.comments())
                    .append(", репостов: ").append(row.shares()).append("\n");
        }
        telegram.sendMessage(chatId, text.toString(), keyboards.afterReport());
    }

    static String formatReport(String network, LocalDate from, LocalDate to, Metrics metrics) {
        StringBuilder text = new StringBuilder()
                .append("Статистика: ").append(network).append("\n")
                .append("Период публикаций: ").append(from).append(" — ").append(to).append("\n\n")
                .append("Публикаций: ").append(metrics.posts()).append("\n")
                .append("Просмотров: ").append(metrics.views()).append("\n")
                .append("Лайков: ").append(metrics.likes()).append("\n")
                .append("Комментариев: ").append(metrics.comments()).append("\n")
                .append("Репостов / отправок: ").append(metrics.shares());
        if (metrics.partialPosts() > 0) {
            text.append("\n\n⚠️ Для ").append(metrics.partialPosts())
                    .append(" публикаций Instagram не вернул часть метрик; недоступные значения учтены как 0.");
        }
        return text.toString();
    }

    private void safeSend(long chatId, String text, ArrayNode keyboard) {
        try {
            telegram.sendMessage(chatId, text, keyboard);
        } catch (Exception sendError) {
            log.error("Could not send message: {}", sendError.getMessage());
        }
    }
}
