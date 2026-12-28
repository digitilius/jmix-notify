// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Domain-agnostic notification publication request submitted by the host application.
 */
public record NotificationRequest(
        String eventType,
        String tenantId,
        List<String> targetRecipients,
        Map<String, Object> payload,
        String idempotencyKey,
        String actionUrl,
        Locale locale,
        List<String> channelsOverride) {

    public NotificationRequest {
        Objects.requireNonNull(eventType, "eventType must not be null");
        if (eventType.isBlank()) {
            throw new IllegalArgumentException("eventType must not be blank");
        }
        targetRecipients = targetRecipients == null ? List.of() : List.copyOf(targetRecipients);
        payload = payload == null ? Map.of() : Map.copyOf(payload);
        channelsOverride = channelsOverride == null ? List.of() : List.copyOf(channelsOverride);
    }

    public static Builder builder(String eventType) {
        return new Builder(eventType);
    }

    public static final class Builder {
        private final String eventType;
        private String tenantId;
        private List<String> targetRecipients = List.of();
        private Map<String, Object> payload = Map.of();
        private String idempotencyKey;
        private String actionUrl;
        private Locale locale;
        private List<String> channelsOverride = List.of();

        private Builder(String eventType) {
            this.eventType = eventType;
        }

        public Builder tenantId(String tenantId) {
            this.tenantId = tenantId;
            return this;
        }

        public Builder targetRecipients(List<String> targetRecipients) {
            this.targetRecipients = targetRecipients == null ? List.of() : List.copyOf(targetRecipients);
            return this;
        }

        public Builder targetRecipient(String recipientId) {
            this.targetRecipients = recipientId == null ? List.of() : List.of(recipientId);
            return this;
        }

        public Builder payload(Map<String, Object> payload) {
            this.payload = payload == null ? Map.of() : Map.copyOf(payload);
            return this;
        }

        public Builder idempotencyKey(String idempotencyKey) {
            this.idempotencyKey = idempotencyKey;
            return this;
        }

        public Builder actionUrl(String actionUrl) {
            this.actionUrl = actionUrl;
            return this;
        }

        public Builder locale(Locale locale) {
            this.locale = locale;
            return this;
        }

        public Builder channelsOverride(List<String> channelsOverride) {
            this.channelsOverride = channelsOverride == null ? List.of() : List.copyOf(channelsOverride);
            return this;
        }

        public NotificationRequest build() {
            return new NotificationRequest(
                    eventType,
                    tenantId,
                    targetRecipients,
                    payload,
                    idempotencyKey,
                    actionUrl,
                    locale,
                    channelsOverride);
        }
    }
}
