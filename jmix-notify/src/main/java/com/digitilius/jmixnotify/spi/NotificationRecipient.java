// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.spi;

import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Resolved notification recipient with optional locale and inline channel addresses.
 */
public record NotificationRecipient(
        String recipientId,
        String tenantId,
        Locale locale,
        Map<String, String> channelAddresses) {

    public NotificationRecipient {
        Objects.requireNonNull(recipientId, "recipientId must not be null");
        channelAddresses = channelAddresses == null ? Map.of() : Map.copyOf(channelAddresses);
    }

    public static NotificationRecipient of(String recipientId, String tenantId) {
        return new NotificationRecipient(recipientId, tenantId, null, Map.of());
    }
}
