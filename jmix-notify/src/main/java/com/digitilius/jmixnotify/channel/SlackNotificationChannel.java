// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.channel;

import com.digitilius.jmixnotify.JmixNotifyProperties;
import com.digitilius.jmixnotify.RenderedNotification;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Built-in {@code slack} channel supporting two delivery modes:
 * <ul>
 *   <li><b>Bot API</b> ({@code chat.postMessage} with {@code Authorization: Bearer <bot-token>}) when
 *       {@code jmix.notify.slack.bot-token} is set and the recipient address is a Slack conversation or user ID
 *       ({@code C...}, {@code D...}, {@code G...}, {@code U...}), falling back to {@code jmix.notify.slack.default-channel};</li>
 *   <li><b>Incoming Webhook</b> when the recipient address is an {@code http://} or {@code https://} URL, or when
 *       no bot token is used and {@code jmix.notify.slack.webhook-url} is configured.</li>
 * </ul>
 * The Slack Web API reports errors as HTTP 200 with {@code {"ok": false, "error": "..."}}, so the JSON body is
 * inspected to classify retryable and permanent failures.
 */
@Component
@ConditionalOnProperty(prefix = "jmix.notify.slack", name = "enabled", havingValue = "true")
public class SlackNotificationChannel implements NotificationChannel {

    public static final String CHANNEL_ID = "slack";

    private static final Set<String> RETRYABLE_API_ERRORS = Set.of(
            "ratelimited",
            "rate_limited",
            "service_unavailable",
            "internal_error",
            "request_timeout",
            "fatal_error");

    private final JmixNotifyProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public SlackNotificationChannel(JmixNotifyProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.getSlack().getConnectTimeout())
                .build();
    }

    @Override
    public String getChannelId() {
        return CHANNEL_ID;
    }

    @Override
    public boolean allowsMissingRecipientAddress() {
        JmixNotifyProperties.Slack slack = properties.getSlack();
        return hasFallbackDestination(slack);
    }

    @Override
    public ChannelDeliveryResult send(RenderedNotification notification, String recipientAddress) {
        JmixNotifyProperties.Slack slack = properties.getSlack();
        String address = recipientAddress == null ? "" : recipientAddress.trim();

        if (isHttpUrl(address)) {
            return sendWebhook(slack, address, notification);
        }

        boolean hasBotToken = !isBlank(slack.getBotToken());
        if (!address.isEmpty()) {
            if (hasBotToken) {
                return sendBotApi(slack, address, notification);
            }
            if (!isBlank(slack.getWebhookUrl())) {
                // Webhook-only setup: the per-user address cannot be used without a bot token.
                return sendWebhook(slack, slack.getWebhookUrl().trim(), notification);
            }
            return ChannelDeliveryResult.permanentFailure("Slack bot token is not configured");
        }

        // No per-user address: fall back to the configured default channel or webhook.
        if (hasBotToken && !isBlank(slack.getDefaultChannel())) {
            return sendBotApi(slack, slack.getDefaultChannel().trim(), notification);
        }
        if (!isBlank(slack.getWebhookUrl())) {
            return sendWebhook(slack, slack.getWebhookUrl().trim(), notification);
        }
        if (hasBotToken) {
            return ChannelDeliveryResult.permanentFailure(
                    "Slack destination is missing: no recipient address and jmix.notify.slack.default-channel is not configured");
        }
        return ChannelDeliveryResult.permanentFailure(
                "Slack is not configured: set jmix.notify.slack.bot-token or jmix.notify.slack.webhook-url");
    }

    private static boolean hasFallbackDestination(JmixNotifyProperties.Slack slack) {
        boolean botDefault = !isBlank(slack.getBotToken()) && !isBlank(slack.getDefaultChannel());
        return botDefault || !isBlank(slack.getWebhookUrl());
    }

    private ChannelDeliveryResult sendBotApi(
            JmixNotifyProperties.Slack slack, String target, RenderedNotification notification) {
        String baseUrl = stripTrailingSlash(slack.getApiBaseUrl());
        URI uri;
        try {
            uri = new URI(baseUrl + "/chat.postMessage");
        } catch (URISyntaxException ex) {
            return ChannelDeliveryResult.permanentFailure("Slack API base URL is invalid");
        }

        Map<String, Object> bodyMap = new LinkedHashMap<>();
        bodyMap.put("channel", target);
        bodyMap.put("text", formatMessageText(notification));

        try {
            String json = objectMapper.writeValueAsString(bodyMap);
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(slack.getReadTimeout())
                    .header("Authorization", "Bearer " + slack.getBotToken().trim())
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return classifyBotApiResponse(response.statusCode(), response.body());
        } catch (IOException ex) {
            return ChannelDeliveryResult.retryableFailure("Slack API I/O error: " + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return ChannelDeliveryResult.retryableFailure("Slack API request interrupted");
        } catch (IllegalArgumentException ex) {
            return ChannelDeliveryResult.permanentFailure("Slack API request is invalid: " + ex.getMessage());
        }
    }

    private ChannelDeliveryResult classifyBotApiResponse(int status, String body) {
        if (status == 429 || status >= 500) {
            return ChannelDeliveryResult.retryableFailure("Slack API HTTP " + status + ": " + truncate(body));
        }
        if (status < 200 || status >= 300) {
            return ChannelDeliveryResult.permanentFailure("Slack API HTTP " + status + ": " + truncate(body));
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(body == null ? "" : body);
        } catch (Exception ex) {
            return ChannelDeliveryResult.permanentFailure("Slack API returned a non-JSON response: " + truncate(body));
        }
        if (root == null || !root.isObject()) {
            return ChannelDeliveryResult.permanentFailure("Slack API returned an unexpected response: " + truncate(body));
        }
        JsonNode ok = root.path("ok");
        if (ok.isBoolean() && ok.asBoolean()) {
            JsonNode ts = root.path("ts");
            String messageId = (ts.isMissingNode() || ts.isNull()) ? null : ts.asString();
            return ChannelDeliveryResult.sent(messageId);
        }
        JsonNode errorNode = root.path("error");
        String error = (errorNode.isMissingNode() || errorNode.isNull()) ? "unknown_error" : errorNode.asString();
        if (RETRYABLE_API_ERRORS.contains(error.toLowerCase(Locale.ROOT))) {
            return ChannelDeliveryResult.retryableFailure("Slack API error: " + error);
        }
        return ChannelDeliveryResult.permanentFailure("Slack API error: " + error);
    }

    private ChannelDeliveryResult sendWebhook(
            JmixNotifyProperties.Slack slack, String webhookUrl, RenderedNotification notification) {
        URI uri;
        try {
            uri = new URI(webhookUrl);
        } catch (URISyntaxException ex) {
            return ChannelDeliveryResult.permanentFailure("Slack webhook URL is invalid");
        }
        if (!isHttpUrl(webhookUrl)) {
            return ChannelDeliveryResult.permanentFailure("Slack webhook URL must start with http:// or https://");
        }

        Map<String, Object> bodyMap = new LinkedHashMap<>();
        bodyMap.put("text", formatMessageText(notification));

        try {
            String json = objectMapper.writeValueAsString(bodyMap);
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(slack.getReadTimeout())
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int status = response.statusCode();
            if (status >= 200 && status < 300) {
                return ChannelDeliveryResult.sent(null);
            }
            if (status == 429 || status >= 500) {
                return ChannelDeliveryResult.retryableFailure("Slack webhook HTTP " + status + ": " + truncate(response.body()));
            }
            return ChannelDeliveryResult.permanentFailure("Slack webhook HTTP " + status + ": " + truncate(response.body()));
        } catch (IOException ex) {
            return ChannelDeliveryResult.retryableFailure("Slack webhook I/O error: " + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return ChannelDeliveryResult.retryableFailure("Slack webhook request interrupted");
        } catch (IllegalArgumentException ex) {
            return ChannelDeliveryResult.permanentFailure("Slack webhook request is invalid: " + ex.getMessage());
        }
    }

    static boolean isHttpUrl(String value) {
        if (value == null) {
            return false;
        }
        String lower = value.toLowerCase(Locale.ROOT);
        return lower.startsWith("http://") || lower.startsWith("https://");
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

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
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
