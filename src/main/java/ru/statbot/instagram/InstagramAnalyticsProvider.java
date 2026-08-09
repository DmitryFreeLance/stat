package ru.statbot.instagram;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ru.statbot.Config;
import ru.statbot.model.Metrics;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class InstagramAnalyticsProvider {
    private static final List<String> INSIGHT_METRICS = List.of("views", "likes", "comments", "shares");
    private final HttpClient http;
    private final ObjectMapper json;
    private final Config config;

    public InstagramAnalyticsProvider(HttpClient http, ObjectMapper json, Config config) {
        this.http = http;
        this.json = json;
        this.config = config;
    }

    public Metrics collect(LocalDate from, LocalDate to) throws AnalyticsException {
        if (!config.instagramConfigured()) {
            throw new AnalyticsException(
                    "Instagram не настроен: задайте INSTAGRAM_ACCESS_TOKEN и, для Facebook mode, INSTAGRAM_USER_ID");
        }
        List<Media> media = fetchMedia(from, to);
        Metrics total = Metrics.empty();
        for (Media item : media) {
            InsightResult insights = fetchInsights(item);
            Metrics current = new Metrics(1, insights.value("views"), insights.value("likes"),
                    insights.value("comments"), insights.value("shares"), insights.partial() ? 1 : 0);
            total = total.add(current);
        }
        return total;
    }

    private List<Media> fetchMedia(LocalDate from, LocalDate to) throws AnalyticsException {
        String account = config.instagramUserId().isBlank() ? "me" : encode(config.instagramUserId());
        String fields = encode("id,timestamp,media_type,like_count,comments_count");
        URI next = URI.create(baseUrl() + "/" + account + "/media?fields=" + fields + "&limit=100");
        List<Media> result = new ArrayList<>();

        int pages = 0;
        while (next != null && pages++ < config.instagramMaxPages()) {
            verifyGraphHost(next);
            JsonNode root = get(next);
            for (JsonNode node : root.path("data")) {
                String timestamp = node.path("timestamp").asText();
                if (timestamp.isBlank()) continue;
                LocalDate published = OffsetDateTime.parse(timestamp).atZoneSameInstant(config.reportZone()).toLocalDate();
                if (!published.isBefore(from) && !published.isAfter(to)) {
                    result.add(new Media(node.path("id").asText(), node.path("like_count").asLong(0),
                            node.path("comments_count").asLong(0)));
                }
            }
            String nextUrl = root.path("paging").path("next").asText();
            next = nextUrl.isBlank() ? null : URI.create(nextUrl);
        }
        if (next != null) {
            throw new AnalyticsException("Достигнут лимит INSTAGRAM_MAX_PAGES; увеличьте его для полного отчёта");
        }
        return result;
    }

    private InsightResult fetchInsights(Media media) throws AnalyticsException {
        Map<String, Long> values = new HashMap<>();
        values.put("likes", media.likes());
        values.put("comments", media.comments());
        boolean partial = false;

        try {
            readInsightResponse(media.id(), String.join(",", INSIGHT_METRICS), values);
        } catch (AnalyticsException combinedFailure) {
            for (String metric : INSIGHT_METRICS) {
                try {
                    readInsightResponse(media.id(), metric, values);
                } catch (AnalyticsException unsupportedForMediaType) {
                    if (!values.containsKey(metric)) values.put(metric, 0L);
                    partial = true;
                }
            }
        }
        for (String metric : INSIGHT_METRICS) values.putIfAbsent(metric, 0L);
        return new InsightResult(values, partial);
    }

    private void readInsightResponse(String mediaId, String metrics, Map<String, Long> values)
            throws AnalyticsException {
        URI uri = URI.create(baseUrl() + "/" + encode(mediaId) + "/insights?metric=" + encode(metrics));
        JsonNode root = get(uri);
        for (JsonNode metric : root.path("data")) {
            String name = metric.path("name").asText();
            JsonNode valueNode = metric.path("values").path(0).path("value");
            if (valueNode.isMissingNode()) valueNode = metric.path("value");
            if (!name.isBlank() && valueNode.isNumber()) values.put(name, valueNode.asLong());
        }
    }

    private JsonNode get(URI uri) throws AnalyticsException {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(java.time.Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + config.instagramToken())
                .header("Accept", "application/json")
                .GET().build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            JsonNode body = json.readTree(response.body());
            if (response.statusCode() / 100 != 2 || body.has("error")) {
                String message = body.path("error").path("message").asText("HTTP " + response.statusCode());
                throw new AnalyticsException("Ошибка Instagram API: " + message);
            }
            return body;
        } catch (IOException e) {
            throw new AnalyticsException("Не удалось прочитать ответ Instagram API", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AnalyticsException("Запрос Instagram API прерван", e);
        }
    }

    private String baseUrl() {
        String host = config.instagramApiMode().equals("facebook")
                ? "graph.facebook.com"
                : "graph.instagram.com";
        return "https://" + host + "/" + config.instagramApiVersion();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private void verifyGraphHost(URI uri) throws AnalyticsException {
        String expectedHost = config.instagramApiMode().equals("facebook")
                ? "graph.facebook.com"
                : "graph.instagram.com";
        if (!"https".equalsIgnoreCase(uri.getScheme()) || !expectedHost.equalsIgnoreCase(uri.getHost())) {
            throw new AnalyticsException("Instagram API вернул небезопасный адрес пагинации");
        }
    }

    private record Media(String id, long likes, long comments) {}
    private record InsightResult(Map<String, Long> values, boolean partial) {
        long value(String name) { return values.getOrDefault(name, 0L); }
    }
}
