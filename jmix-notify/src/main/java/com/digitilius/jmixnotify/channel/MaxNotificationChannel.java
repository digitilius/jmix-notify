// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.channel;

import com.digitilius.jmixnotify.JmixNotifyProperties;
import com.digitilius.jmixnotify.RenderedNotification;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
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
 * Built-in {@code max} channel sending messages through the VK Max Bot API
 * ({@code POST <baseUrl>/messages?user_id=<id>} with {@code Authorization: <token>}).
 */
@Component
@ConditionalOnProperty(prefix = "jmix.notify.max", name = "enabled", havingValue = "true")
public class MaxNotificationChannel implements NotificationChannel {

    public static final String CHANNEL_ID = "max";

    private final JmixNotifyProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public MaxNotificationChannel(JmixNotifyProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.getMax().getRequestTimeout())
                .build();
    }

    @Override
    public String getChannelId() {
        return CHANNEL_ID;
    }

    @Override
    public ChannelDeliveryResult send(RenderedNotification notification, String recipientAddress) {
        JmixNotifyProperties.Max max = properties.getMax();
        if (max.getBotToken() == null || max.getBotToken().isBlank()) {
            return ChannelDeliveryResult.permanentFailure("Max bot token is not configured");
        }
        String baseUrl = stripTrailingSlash(max.getBaseUrl());
        String encodedUserId = URLEncoder.encode(recipientAddress, StandardCharsets.UTF_8);
        URI uri = URI.create(baseUrl + "/messages?user_id=" + encodedUserId);

        String text = formatMessageText(notification);
        Map<String, Object> bodyMap = new LinkedHashMap<>();
        bodyMap.put("text", text);

        try {
            String json = objectMapper.writeValueAsString(bodyMap);
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(max.getRequestTimeout())
                    .header("Authorization", max.getBotToken())
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int status = response.statusCode();
            if (status >= 200 && status < 300) {
                String messageId = extractMessageId(response.body());
                return ChannelDeliveryResult.sent(messageId);
            }
            if (status == 429 || status >= 500) {
                return ChannelDeliveryResult.retryableFailure("Max API HTTP " + status + ": " + truncate(response.body()));
            }
            return ChannelDeliveryResult.permanentFailure("Max API HTTP " + status + ": " + truncate(response.body()));
        } catch (IOException ex) {
            return ChannelDeliveryResult.retryableFailure("Max API I/O error: " + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return ChannelDeliveryResult.retryableFailure("Max API request interrupted");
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
            JsonNode mid = root.path("message").path("body").path("mid");
            if (mid.isString() && !mid.asString().isBlank()) {
                return mid.asString();
            }
            JsonNode direct = root.path("message_id");
            if (!direct.isMissingNode() && !direct.isNull()) {
                return direct.asString();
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
