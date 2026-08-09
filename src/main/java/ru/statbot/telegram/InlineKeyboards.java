package ru.statbot.telegram;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.Locale;

public final class InlineKeyboards {
    private static final Locale RU = Locale.forLanguageTag("ru");
    private final ObjectMapper json;

    public InlineKeyboards(ObjectMapper json) {
        this.json = json;
    }

    public ArrayNode main() {
        ArrayNode keyboard = json.createArrayNode();
        keyboard.add(row(button("📊 Новый отчёт", "menu:stats")));
        keyboard.add(row(button("🗂 История отчётов", "menu:history")));
        return keyboard;
    }

    public ArrayNode networks() {
        ArrayNode keyboard = json.createArrayNode();
        keyboard.add(row(button("Instagram", "network:instagram")));
        keyboard.add(row(button("ВКонтакте — скоро", "network:future"), button("YouTube — скоро", "network:future")));
        keyboard.add(row(button("TikTok — скоро", "network:future"), button("Telegram — скоро", "network:future")));
        keyboard.add(row(button("↩️ В меню", "menu:main")));
        return keyboard;
    }

    public ArrayNode calendar(String phase, YearMonth month) {
        ArrayNode keyboard = json.createArrayNode();
        keyboard.add(row(button("‹", "cal:" + phase + ":" + month.minusMonths(1)),
                button(month.getMonth().getDisplayName(TextStyle.FULL_STANDALONE, RU) + " " + month.getYear(), "noop"),
                button("›", "cal:" + phase + ":" + month.plusMonths(1))));
        keyboard.add(row(button("Пн", "noop"), button("Вт", "noop"), button("Ср", "noop"),
                button("Чт", "noop"), button("Пт", "noop"), button("Сб", "noop"), button("Вс", "noop")));

        ArrayNode week = json.createArrayNode();
        int blanks = month.atDay(1).getDayOfWeek().getValue() - DayOfWeek.MONDAY.getValue();
        for (int i = 0; i < blanks; i++) week.add(button(" ", "noop"));
        for (int day = 1; day <= month.lengthOfMonth(); day++) {
            LocalDate date = month.atDay(day);
            week.add(button(Integer.toString(day), "date:" + phase + ":" + date));
            if (week.size() == 7) {
                keyboard.add(week);
                week = json.createArrayNode();
            }
        }
        while (!week.isEmpty() && week.size() < 7) week.add(button(" ", "noop"));
        if (!week.isEmpty()) keyboard.add(week);
        keyboard.add(row(button("❌ Отмена", "menu:main")));
        return keyboard;
    }

    public ArrayNode afterReport() {
        ArrayNode keyboard = json.createArrayNode();
        keyboard.add(row(button("📊 Ещё отчёт", "menu:stats"), button("🗂 История", "menu:history")));
        keyboard.add(row(button("↩️ В меню", "menu:main")));
        return keyboard;
    }

    private ObjectNode button(String text, String callbackData) {
        ObjectNode button = json.createObjectNode();
        button.put("text", text);
        button.put("callback_data", callbackData);
        return button;
    }

    private ArrayNode row(ObjectNode... buttons) {
        ArrayNode row = json.createArrayNode();
        for (ObjectNode button : buttons) row.add(button);
        return row;
    }
}
