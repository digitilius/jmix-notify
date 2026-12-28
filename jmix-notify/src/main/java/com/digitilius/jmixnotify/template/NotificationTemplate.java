// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.template;

import java.util.Locale;
import java.util.Objects;

/**
 * FreeMarker template definition for an event type, channel (or {@code *} wildcard), and optional locale.
 */
public record NotificationTemplate(
        String eventType,
        String channelId,
        Locale locale,
        String titleTemplate,
        String bodyTemplate) {

    public static final String ANY_CHANNEL = "*";

    public NotificationTemplate {
        Objects.requireNonNull(eventType, "eventType must not be null");
        Objects.requireNonNull(channelId, "channelId must not be null");
        Objects.requireNonNull(bodyTemplate, "bodyTemplate must not be null");
    }

    public static NotificationTemplate of(String eventType, String channelId, String titleTemplate, String bodyTemplate) {
        return new NotificationTemplate(eventType, channelId, null, titleTemplate, bodyTemplate);
    }

    public static NotificationTemplate of(
            String eventType, String channelId, Locale locale, String titleTemplate, String bodyTemplate) {
        return new NotificationTemplate(eventType, channelId, locale, titleTemplate, bodyTemplate);
    }
}
