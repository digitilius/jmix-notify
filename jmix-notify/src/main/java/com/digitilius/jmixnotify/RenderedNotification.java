// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify;

import java.util.UUID;

/**
 * Fully rendered notification message ready to be sent by a channel implementation.
 */
public record RenderedNotification(
        UUID deliveryId,
        String tenantId,
        String recipientId,
        String eventType,
        String channelId,
        String title,
        String body,
        String actionUrl,
        String idempotencyKey) {
}
