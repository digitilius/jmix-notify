// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.delivery;

import com.digitilius.jmixnotify.JmixNotifyProperties;
import com.digitilius.jmixnotify.entity.NotifyDelivery;
import com.digitilius.jmixnotify.entity.NotifyInboxItem;
import com.digitilius.jmixnotify.entity.NotifyLinkToken;
import io.jmix.core.UnconstrainedDataManager;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Purges delivery records, inbox items, and expired link tokens older than the configured retention period
 * (default 30 days).
 */
@Service
public class NotificationRetentionService {

    private final UnconstrainedDataManager dataManager;
    private final JmixNotifyProperties properties;
    private final Clock clock;

    public NotificationRetentionService(
            UnconstrainedDataManager dataManager, JmixNotifyProperties properties, Clock clock) {
        this.dataManager = dataManager;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(cron = "${jmix.notify.retention.cron:0 0 3 * * *}")
    public void scheduledCleanup() {
        if (!properties.getRetention().isCleanupEnabled()) {
            return;
        }
        purgeExpired(clock.instant());
    }

    @Transactional
    public RetentionResult purgeExpired() {
        return purgeExpired(clock.instant());
    }

    @Transactional
    public RetentionResult purgeExpired(Instant nowInstant) {
        int retentionDays = Math.max(1, properties.getRetention().getDays());
        OffsetDateTime cutoff = OffsetDateTime.ofInstant(nowInstant.minus(retentionDays, ChronoUnit.DAYS), ZoneOffset.UTC);
        OffsetDateTime now = OffsetDateTime.ofInstant(nowInstant, ZoneOffset.UTC);

        List<NotifyDelivery> oldDeliveries = dataManager.load(NotifyDelivery.class)
                .query("select e from jntf_NotifyDelivery e where e.createdAt < :cutoff")
                .parameter("cutoff", cutoff)
                .list();
        for (NotifyDelivery delivery : oldDeliveries) {
            dataManager.remove(delivery);
        }

        List<NotifyInboxItem> oldInboxItems = dataManager.load(NotifyInboxItem.class)
                .query("select e from jntf_NotifyInboxItem e where e.createdAt < :cutoff")
                .parameter("cutoff", cutoff)
                .list();
        for (NotifyInboxItem item : oldInboxItems) {
            dataManager.remove(item);
        }

        List<NotifyLinkToken> expiredTokens = dataManager.load(NotifyLinkToken.class)
                .query("select e from jntf_NotifyLinkToken e where e.expiresAt < :now")
                .parameter("now", now)
                .list();
        for (NotifyLinkToken token : expiredTokens) {
            dataManager.remove(token);
        }

        return new RetentionResult(oldDeliveries.size(), oldInboxItems.size(), expiredTokens.size());
    }

    public record RetentionResult(int deliveriesDeleted, int inboxItemsDeleted, int linkTokensDeleted) {
    }
}
