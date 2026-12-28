// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.max;

import com.digitilius.jmixnotify.JmixNotifyProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Webhook endpoint receiving VK Max Bot API updates ({@code bot_started}, {@code bot_stopped}).
 * <p>
 * Mandatory secret header verification: every request must carry {@code X-Max-Bot-Api-Secret}
 * matching {@code jmix.notify.max.webhook-secret}. If no secret is configured or the header is
 * missing/invalid, the request is rejected.
 */
@RestController
@ConditionalOnProperty(prefix = "jmix.notify.max", name = "enabled", havingValue = "true")
public class MaxWebhookController {

    public static final String SECRET_HEADER = "X-Max-Bot-Api-Secret";

    private final JmixNotifyProperties properties;
    private final MaxAccountLinkingService linkingService;
    private final ObjectMapper objectMapper;

    public MaxWebhookController(
            JmixNotifyProperties properties,
            MaxAccountLinkingService linkingService,
            ObjectMapper objectMapper) {
        this.properties = properties;
        this.linkingService = linkingService;
        this.objectMapper = objectMapper;
    }

    @PostMapping("${jmix.notify.max.webhook-path:/jmix-notify/webhooks/max}")
    public ResponseEntity<Map<String, Object>> handleWebhook(
            @RequestHeader(name = SECRET_HEADER, required = false) String providedSecret,
            @RequestBody(required = false) String rawBody) {
        String configuredSecret = properties.getMax().getWebhookSecret();
        if (configuredSecret == null || configuredSecret.isBlank()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Webhook secret is not configured"));
        }
        if (providedSecret == null || !constantTimeEquals(configuredSecret, providedSecret)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid webhook secret"));
        }
        if (rawBody == null || rawBody.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Empty webhook payload"));
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(rawBody);
        } catch (Exception ex) {
            return ResponseEntity.badRequest().body(Map.of("error", "Malformed JSON payload"));
        }

        String updateType = root.path("update_type").asString("");
        if ("bot_started".equals(updateType)) {
            String payload = root.path("payload").asString("");
            String userId = extractUserId(root);
            boolean linked = linkingService.handleBotStarted(payload, userId);
            return ResponseEntity.ok(Map.of("updateType", updateType, "linked", linked));
        }
        if ("bot_stopped".equals(updateType)) {
            String userId = extractUserId(root);
            int deactivated = linkingService.handleBotStopped(userId);
            return ResponseEntity.ok(Map.of("updateType", updateType, "deactivated", deactivated));
        }
        return ResponseEntity.ok(Map.of("updateType", updateType, "ignored", true));
    }

    private String extractUserId(JsonNode root) {
        JsonNode nested = root.path("user").path("user_id");
        if (!nested.isMissingNode() && !nested.isNull()) {
            return nested.asString();
        }
        JsonNode direct = root.path("user_id");
        if (!direct.isMissingNode() && !direct.isNull()) {
            return direct.asString();
        }
        return "";
    }

    private static boolean constantTimeEquals(String expected, String actual) {
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }
}
