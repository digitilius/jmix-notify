// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.channel;

import com.digitilius.jmixnotify.JmixNotifyProperties;
import com.digitilius.jmixnotify.RenderedNotification;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Built-in {@code telegram} channel sending messages through the Telegram Bot API ({@code sendMessage}).
 */
@Component
@ConditionalOnProperty(prefix = "jmix.notify.telegram", name = "enabled", havingValue = "true")
public class TelegramNotificationChannel implements NotificationChannel {

    public static final String CHANNEL_ID = "telegram";

    private final JmixNotifyProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public TelegramNotificationChannel(JmixNotifyProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.getTelegram().getRequestTimeout())
                .build();
    }

    @Override
    public String getChannelId() {
        return CHANNEL_ID;
    }

    @Override
    public ChannelDeliveryResult send(RenderedNotification notification, String recipientAddress) {
        JmixNotifyProperties.Telegram telegram = properties.getTelegram();
        if (telegram.getBotToken() == null || telegram.getBotToken().isBlank()) {
            return ChannelDeliveryResult.permanentFailure("Telegram bot token is not configured");
        }
        String baseUrl = stripTrailingSlash(telegram.getBaseUrl());
        URI uri = URI.create(baseUrl + "/bot" + telegram.getBotToken() + "/sendMessage");

        Map<String, Object> bodyMap = new LinkedHashMap<>();
        bodyMap.put("chat_id", recipientAddress);
        bodyMap.put("text", formatMessageText(notification));
        if (telegram.getParseMode() != null && !telegram.getParseMode().isBlank()) {
            bodyMap.put("parse_mode", telegram.getParseMode());
        }

        try {
            String json = objectMapper.writeValueAsString(bodyMap);
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(telegram.getRequestTimeout())
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int status = response.statusCode();
            if (status >= 200 && status < 300) {
                return ChannelDeliveryResult.sent(extractMessageId(response.body()));
            }
            if (status == 429 || status >= 500) {
                return ChannelDeliveryResult.retryableFailure("Telegram API HTTP " + status + ": " + truncate(response.body()));
            }
            return ChannelDeliveryResult.permanentFailure("Telegram API HTTP " + status + ": " + truncate(response.body()));
        } catch (IOException ex) {
            return ChannelDeliveryResult.retryableFailure("Telegram API I/O error: " + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return ChannelDeliveryResult.retryableFailure("Telegram API request interrupted");
        }
    }

    private String formatMessageText(RenderedNotification notification) {
        StringBuilder sb = new StringBuilder();
        if (notification.title() != null && !notification.title().isBlank()) {
            sb.append(notification.title()).append("\n\n");
        }
        sb.append(notification.body());
        if (notification.actionUrl() != null && !notification.actionUrl().isBlank()) {
            sb.append("\n\n").append(notification.actionUrl());
        }
        return sb.toString();
    }

    private String extractMessageId(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode mid = root.path("result").path("message_id");
            if (!mid.isMissingNode() && !mid.isNull()) {
                return mid.asString();
            }
        } catch (Exception ignored) {
            // Non-JSON or unexpected payload; delivery itself succeeded with 2xx.
        }
        return null;
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static String truncate(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 300 ? s.substring(0, 300) : s;
    }
}
