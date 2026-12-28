// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.spi;

import java.util.Optional;

/**
 * Fallback {@link NotificationHostSpi} active when the host does not provide its own bean.
 */
public class DefaultNotificationHostSpi implements NotificationHostSpi {

    @Override
    public Optional<NotificationActor> currentActor() {
        return Optional.empty();
    }
}
