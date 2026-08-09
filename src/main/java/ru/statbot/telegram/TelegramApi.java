package ru.statbot.telegram;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

public final class TelegramApi {
    private final HttpClient http;
    private final ObjectMapper json;
    private final String baseUrl;

    public TelegramApi(HttpClient http, ObjectMapper json, String token) {
        this.http = http;
        this.json = json;
        this.baseUrl = "https://api.telegram.org/bot" + token + "/";
    }

    public ArrayNode getUpdates(long offset) throws IOException, InterruptedException {
        ObjectNode payload = json.createObjectNode();
        payload.put("offset", offset);
        payload.put("timeout", 45);
        payload.put("limit", 100);
        payload.putArray("allowed_updates").add("message").add("callback_query");
        JsonNode response = call("getUpdates", payload, Duration.ofSeconds(55));
        return (ArrayNode) response.path("result");
    }

    public void sendMessage(long chatId, String text, ArrayNode inlineKeyboard) throws IOException, InterruptedException {
        ObjectNode payload = json.createObjectNode();
        payload.put("chat_id", chatId);
        payload.put("text", text);
        if (inlineKeyboard != null) {
            ObjectNode markup = payload.putObject("reply_markup");
            markup.set("inline_keyboard", inlineKeyboard);
        }
        call("sendMessage", payload, Duration.ofSeconds(20));
    }

    public void answerCallback(String callbackId, String text, boolean alert) throws IOException, InterruptedException {
        ObjectNode payload = json.createObjectNode();
        payload.put("callback_query_id", callbackId);
        if (text != null && !text.isBlank()) payload.put("text", text);
        payload.put("show_alert", alert);
        call("answerCallbackQuery", payload, Duration.ofSeconds(20));
    }

    public ObjectMapper json() {
        return json;
    }

    private JsonNode call(String method, ObjectNode payload, Duration timeout)
            throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + method))
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload)))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        JsonNode body = json.readTree(response.body());
        if (response.statusCode() / 100 != 2 || !body.path("ok").asBoolean(false)) {
            throw new IOException("Telegram API error: " + body.path("description").asText("HTTP " + response.statusCode()));
        }
        return body;
    }
}
