package ru.statbot;

import java.nio.file.Path;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

public record Config(
        String telegramToken,
        Set<Long> allowedUserIds,
        String instagramToken,
        String instagramUserId,
        String instagramApiMode,
        String instagramApiVersion,
        int instagramMaxPages,
        Path sqlitePath,
        ZoneId reportZone
) {
    public static Config fromEnvironment() {
        String telegramToken = required("TELEGRAM_BOT_TOKEN");
        Set<Long> allowed = parseIds(env("ALLOWED_TELEGRAM_USER_IDS", ""));
        int maxPages = Integer.parseInt(env("INSTAGRAM_MAX_PAGES", "100"));
        if (maxPages < 1 || maxPages > 10_000) {
            throw new IllegalArgumentException("INSTAGRAM_MAX_PAGES must be between 1 and 10000");
        }
        String apiMode = env("INSTAGRAM_API_MODE", "instagram").toLowerCase();
        if (!apiMode.equals("instagram") && !apiMode.equals("facebook")) {
            throw new IllegalArgumentException("INSTAGRAM_API_MODE must be instagram or facebook");
        }
        return new Config(
                telegramToken,
                allowed,
                env("INSTAGRAM_ACCESS_TOKEN", ""),
                env("INSTAGRAM_USER_ID", ""),
                apiMode,
                env("INSTAGRAM_API_VERSION", "v26.0"),
                maxPages,
                Path.of(env("SQLITE_PATH", "data/statbot.db")),
                ZoneId.of(env("REPORT_TIMEZONE", "UTC"))
        );
    }

    public boolean instagramConfigured() {
        return !instagramToken.isBlank()
                && (!instagramApiMode.equals("facebook") || !instagramUserId.isBlank());
    }

    public boolean userAllowed(long userId) {
        return allowedUserIds.isEmpty() || allowedUserIds.contains(userId);
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalArgumentException(name + " is required");
        return value;
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private static Set<Long> parseIds(String value) {
        if (value.isBlank()) return Set.of();
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Long::parseLong)
                .collect(Collectors.toUnmodifiableSet());
    }
}
