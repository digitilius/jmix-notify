// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify;

import java.util.List;
import java.util.Objects;

/**
 * Declares a notification event type, its default delivery channels, and whether users may opt out.
 */
public record NotificationEventType(
        String code,
        List<String> defaultChannels,
        boolean allowUserOptOut,
        String description) {

    public NotificationEventType {
        Objects.requireNonNull(code, "code must not be null");
        if (code.isBlank()) {
            throw new IllegalArgumentException("code must not be blank");
        }
        defaultChannels = defaultChannels == null ? List.of() : List.copyOf(defaultChannels);
    }

    public static NotificationEventType of(String code, List<String> defaultChannels, boolean allowUserOptOut) {
        return new NotificationEventType(code, defaultChannels, allowUserOptOut, "");
    }
}
