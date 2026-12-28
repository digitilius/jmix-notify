// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.template;

import java.util.Locale;
import java.util.Optional;

/**
 * SPI for resolving a {@link NotificationTemplate} by event type, channel, and locale.
 */
public interface NotificationTemplateResolver {

    Optional<NotificationTemplate> resolve(String eventType, String channelId, Locale locale);
}
