// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.spi;

import com.digitilius.jmixnotify.NotificationRequest;
import java.util.List;
import java.util.Map;

/**
 * Default recipient resolver that forwards {@link NotificationRequest#targetRecipients()} directly.
 */
public class DefaultNotificationRecipientResolver implements NotificationRecipientResolver {

    @Override
    public List<NotificationRecipient> resolve(NotificationRequest request) {
        return request.targetRecipients().stream()
                .distinct()
                .map(id -> new NotificationRecipient(id, request.tenantId(), request.locale(), Map.of()))
                .toList();
    }
}
