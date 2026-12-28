// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify;

import com.digitilius.jmixnotify.entity.NotifyDelivery;
import java.util.List;

/**
 * Entry point for host applications to publish notification events.
 * <p>
 * Safe to call inside a host transaction: delivery records participate in the surrounding
 * transaction (so a rollback leaves no records behind) and asynchronous channel dispatch
 * runs only after the transaction commits.
 */
public interface NotificationPublisher {

    /**
     * Publishes a notification request into the delivery outbox and schedules post-commit dispatch.
     *
     * @param request notification request
     * @return created delivery records (empty if deduplicated or no eligible recipients/channels)
     */
    List<NotifyDelivery> publish(NotificationRequest request);
}
