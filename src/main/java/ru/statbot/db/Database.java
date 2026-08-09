package ru.statbot.db;

import ru.statbot.model.Metrics;
import ru.statbot.model.Session;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class Database {
    private final String jdbcUrl;

    public Database(Path path) throws IOException {
        Path absolute = path.toAbsolutePath();
        Path parent = absolute.getParent();
        if (parent != null) Files.createDirectories(parent);
        this.jdbcUrl = "jdbc:sqlite:" + absolute;
    }

    public void initialize() throws SQLException {
        try (Connection connection = open()) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA journal_mode=WAL");
            }
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA busy_timeout=5000");
            }
            try (Statement statement = connection.createStatement()) {
                statement.execute("""
                    CREATE TABLE IF NOT EXISTS sessions (
                        chat_id INTEGER PRIMARY KEY,
                        state TEXT NOT NULL,
                        network TEXT,
                        date_from TEXT,
                        updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                    )
                    """);
            }
            try (Statement statement = connection.createStatement()) {
                statement.execute("""
                    CREATE TABLE IF NOT EXISTS reports (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        chat_id INTEGER NOT NULL,
                        network TEXT NOT NULL,
                        date_from TEXT NOT NULL,
                        date_to TEXT NOT NULL,
                        posts INTEGER NOT NULL,
                        views INTEGER NOT NULL,
                        likes INTEGER NOT NULL,
                        comments INTEGER NOT NULL,
                        shares INTEGER NOT NULL,
                        partial_posts INTEGER NOT NULL DEFAULT 0,
                        created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                    )
                    """);
            }
        }
    }

    public Session getSession(long chatId) throws SQLException {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT state, network, date_from FROM sessions WHERE chat_id = ?")) {
            statement.setLong(1, chatId);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) return Session.idle();
                String rawDate = rs.getString("date_from");
                return new Session(Session.State.valueOf(rs.getString("state")), rs.getString("network"),
                        rawDate == null ? null : LocalDate.parse(rawDate));
            }
        }
    }

    public void saveSession(long chatId, Session session) throws SQLException {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO sessions(chat_id, state, network, date_from, updated_at)
                     VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP)
                     ON CONFLICT(chat_id) DO UPDATE SET
                       state=excluded.state, network=excluded.network,
                       date_from=excluded.date_from, updated_at=CURRENT_TIMESTAMP
                     """)) {
            statement.setLong(1, chatId);
            statement.setString(2, session.state().name());
            statement.setString(3, session.network());
            statement.setString(4, session.dateFrom() == null ? null : session.dateFrom().toString());
            statement.executeUpdate();
        }
    }

    public void saveReport(long chatId, String network, LocalDate from, LocalDate to, Metrics metrics) throws SQLException {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO reports(chat_id, network, date_from, date_to, posts, views, likes,
                                         comments, shares, partial_posts)
                     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                     """)) {
            statement.setLong(1, chatId);
            statement.setString(2, network);
            statement.setString(3, from.toString());
            statement.setString(4, to.toString());
            statement.setLong(5, metrics.posts());
            statement.setLong(6, metrics.views());
            statement.setLong(7, metrics.likes());
            statement.setLong(8, metrics.comments());
            statement.setLong(9, metrics.shares());
            statement.setInt(10, metrics.partialPosts());
            statement.executeUpdate();
        }
    }

    public List<ReportRow> recentReports(long chatId, int limit) throws SQLException {
        List<ReportRow> result = new ArrayList<>();
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT network, date_from, date_to, posts, views, likes, comments, shares, created_at
                     FROM reports WHERE chat_id = ? ORDER BY id DESC LIMIT ?
                     """)) {
            statement.setLong(1, chatId);
            statement.setInt(2, limit);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    result.add(new ReportRow(rs.getString(1), rs.getString(2), rs.getString(3),
                            rs.getLong(4), rs.getLong(5), rs.getLong(6), rs.getLong(7),
                            rs.getLong(8), rs.getString(9)));
                }
            }
        }
        return result;
    }

    private Connection open() throws SQLException {
        Connection connection = DriverManager.getConnection(jdbcUrl);
        try (var statement = connection.createStatement()) {
            statement.execute("PRAGMA busy_timeout=5000");
        }
        return connection;
    }

    public record ReportRow(String network, String from, String to, long posts, long views,
                            long likes, long comments, long shares, String createdAt) {}
}
