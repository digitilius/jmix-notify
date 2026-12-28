// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.spi;

import java.util.Objects;

/**
 * Identifies the current authenticated user and tenant as resolved by the host application.
 */
public record NotificationActor(String userId, String tenantId) {

    public NotificationActor {
        Objects.requireNonNull(userId, "userId must not be null");
    }
}
