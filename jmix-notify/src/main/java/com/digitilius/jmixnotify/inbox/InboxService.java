// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.inbox;

import com.digitilius.jmixnotify.RenderedNotification;
import com.digitilius.jmixnotify.entity.NotifyInboxItem;
import com.digitilius.jmixnotify.spi.InAppNotificationListener;
import io.jmix.core.UnconstrainedDataManager;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages the persistent in-app notification inbox with strict tenant and recipient isolation.
 */
@Service
public class InboxService {

    private static final Logger log = LoggerFactory.getLogger(InboxService.class);

    private final UnconstrainedDataManager dataManager;
    private final List<InAppNotificationListener> listeners;
    private final Clock clock;

    public InboxService(
            UnconstrainedDataManager dataManager,
            List<InAppNotificationListener> listeners,
            Clock clock) {
        this.dataManager = dataManager;
        this.listeners = listeners == null ? List.of() : List.copyOf(listeners);
        this.clock = clock;
    }

    @Transactional
    public InboxItemView createItem(RenderedNotification notification) {
        NotifyInboxItem item = dataManager.create(NotifyInboxItem.class);
        item.setTenantId(notification.tenantId());
        item.setRecipientId(notification.recipientId());
        item.setEventType(notification.eventType());
        item.setTitle(notification.title());
        item.setBody(notification.body());
        item.setActionUrl(notification.actionUrl());
        item.setIdempotencyKey(notification.idempotencyKey());
        item.setCreatedAt(OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC));
        NotifyInboxItem saved = dataManager.save(item);
        InboxItemView view = InboxItemView.from(saved);

        for (InAppNotificationListener listener : listeners) {
            try {
                listener.onInboxItemCreated(view);
            } catch (Exception ex) {
                log.warn("InAppNotificationListener {} failed for inbox item {}: {}",
                        listener.getClass().getName(), view.id(), ex.getMessage(), ex);
            }
        }
        return view;
    }

    public List<InboxItemView> listItems(String tenantId, String recipientId, boolean unreadOnly, int limit) {
        Objects.requireNonNull(recipientId, "recipientId must not be null");
        int maxResults = limit <= 0 ? 50 : Math.min(limit, 500);
        StringBuilder jpql = new StringBuilder("select e from jntf_NotifyInboxItem e where e.recipientId = :recipientId");
        if (tenantId == null) {
            jpql.append(" and e.tenantId is null");
        } else {
            jpql.append(" and e.tenantId = :tenantId");
        }
        if (unreadOnly) {
            jpql.append(" and e.readAt is null");
        }
        jpql.append(" order by e.createdAt desc");

        var loader = dataManager.load(NotifyInboxItem.class)
                .query(jpql.toString())
                .parameter("recipientId", recipientId)
                .maxResults(maxResults);
        if (tenantId != null) {
            loader.parameter("tenantId", tenantId);
        }
        return loader.list().stream().map(InboxItemView::from).toList();
    }

    public long countUnread(String tenantId, String recipientId) {
        Objects.requireNonNull(recipientId, "recipientId must not be null");
        String jpql = tenantId == null
                ? "select count(e) from jntf_NotifyInboxItem e where e.recipientId = :recipientId and e.tenantId is null and e.readAt is null"
                : "select count(e) from jntf_NotifyInboxItem e where e.recipientId = :recipientId and e.tenantId = :tenantId and e.readAt is null";
        var loader = dataManager.loadValue(jpql, Long.class)
                .parameter("recipientId", recipientId);
        if (tenantId != null) {
            loader.parameter("tenantId", tenantId);
        }
        return loader.one();
    }

    @Transactional
    public Optional<InboxItemView> markAsRead(String tenantId, String recipientId, UUID itemId) {
        Objects.requireNonNull(recipientId, "recipientId must not be null");
        Objects.requireNonNull(itemId, "itemId must not be null");
        Optional<NotifyInboxItem> found = dataManager.load(NotifyInboxItem.class)
                .id(itemId)
                .optional();
        if (found.isEmpty()) {
            return Optional.empty();
        }
        NotifyInboxItem item = found.get();
        if (!Objects.equals(item.getTenantId(), tenantId) || !Objects.equals(item.getRecipientId(), recipientId)) {
            return Optional.empty();
        }
        if (item.getReadAt() == null) {
            item.setReadAt(OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC));
            item = dataManager.save(item);
        }
        return Optional.of(InboxItemView.from(item));
    }

    @Transactional
    public int markAllAsRead(String tenantId, String recipientId) {
        Objects.requireNonNull(recipientId, "recipientId must not be null");
        String jpql = tenantId == null
                ? "select e from jntf_NotifyInboxItem e where e.recipientId = :recipientId and e.tenantId is null and e.readAt is null"
                : "select e from jntf_NotifyInboxItem e where e.recipientId = :recipientId and e.tenantId = :tenantId and e.readAt is null";
        var loader = dataManager.load(NotifyInboxItem.class)
                .query(jpql)
                .parameter("recipientId", recipientId);
        if (tenantId != null) {
            loader.parameter("tenantId", tenantId);
        }
        List<NotifyInboxItem> unread = loader.list();
        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        for (NotifyInboxItem item : unread) {
            item.setReadAt(now);
            dataManager.save(item);
        }
        return unread.size();
    }
}
