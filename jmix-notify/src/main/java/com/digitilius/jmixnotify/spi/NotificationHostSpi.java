// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.spi;

import java.util.Objects;
import java.util.Optional;

/**
 * Host application SPI supplying the current actor, visibility checks, and optional base action URL.
 */
public interface NotificationHostSpi {

    /**
     * Returns the current authenticated actor, if available.
     */
    Optional<NotificationActor> currentActor();

    /**
     * Verifies whether the given actor is allowed to view notifications belonging to the target tenant and recipient.
     */
    default boolean canView(NotificationActor actor, String tenantId, String recipientId) {
        if (actor == null) {
            return false;
        }
        return Objects.equals(actor.tenantId(), tenantId)
                && Objects.equals(actor.userId(), recipientId);
    }

    /**
     * Optional base URL prepended to relative {@code actionUrl} values (for example {@code https://app.example.com}).
     */
    default Optional<String> baseActionUrl(String tenantId) {
        return Optional.empty();
    }
}
