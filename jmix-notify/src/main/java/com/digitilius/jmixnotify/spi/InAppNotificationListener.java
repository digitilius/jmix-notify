// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.spi;

import com.digitilius.jmixnotify.inbox.InboxItemView;

/**
 * Optional callback SPI invoked whenever an in-app notification item is created.
 * <p>
 * Hosts may implement this interface to push live badge updates over SSE (for example via {@code jmix-sse})
 * without introducing any compile-time dependency between {@code jmix-notify} and {@code jmix-sse}.
 */
@FunctionalInterface
public interface InAppNotificationListener {

    void onInboxItemCreated(InboxItemView item);
}
