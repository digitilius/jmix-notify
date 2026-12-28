// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.inbox;

import com.digitilius.jmixnotify.entity.NotifyInboxItem;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Immutable read projection of an in-app notification inbox item.
 */
public record InboxItemView(
        UUID id,
        String tenantId,
        String recipientId,
        String eventType,
        String title,
        String body,
        String actionUrl,
        OffsetDateTime readAt,
        OffsetDateTime createdAt) {

    public boolean isUnread() {
        return readAt == null;
    }

    public static InboxItemView from(NotifyInboxItem entity) {
        return new InboxItemView(
                entity.getId(),
                entity.getTenantId(),
                entity.getRecipientId(),
                entity.getEventType(),
                entity.getTitle(),
                entity.getBody(),
                entity.getActionUrl(),
                entity.getReadAt(),
                entity.getCreatedAt());
    }
}
