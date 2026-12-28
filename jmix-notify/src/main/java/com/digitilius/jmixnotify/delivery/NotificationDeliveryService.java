// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.delivery;

import com.digitilius.jmixnotify.JmixNotifyProperties;
import com.digitilius.jmixnotify.RenderedNotification;
import com.digitilius.jmixnotify.channel.ChannelDeliveryResult;
import com.digitilius.jmixnotify.channel.NotificationChannel;
import com.digitilius.jmixnotify.entity.DeliveryStatus;
import com.digitilius.jmixnotify.entity.NotifyDelivery;
import io.jmix.core.UnconstrainedDataManager;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dispatches due outbox deliveries across registered {@link NotificationChannel} implementations
 * with exponential backoff retry handling and permanent-failure classification.
 */
@Service
public class NotificationDeliveryService {

    private static final Logger log = LoggerFactory.getLogger(NotificationDeliveryService.class);

    private final UnconstrainedDataManager dataManager;
    private final JmixNotifyProperties properties;
    private final Map<String, NotificationChannel> channelsById;
    private final Clock clock;

    public NotificationDeliveryService(
            UnconstrainedDataManager dataManager,
            JmixNotifyProperties properties,
            List<NotificationChannel> channels,
            Clock clock) {
        this.dataManager = dataManager;
        this.properties = properties;
        this.channelsById = new LinkedHashMap<>();
        if (channels != null) {
            for (NotificationChannel channel : channels) {
                this.channelsById.put(channel.getChannelId(), channel);
            }
        }
        this.clock = clock;
    }

    /**
     * Processes all pending and retry-due deliveries whose {@code nextAttemptAt} is at or before now.
     *
     * @return number of deliveries attempted
     */
    @Transactional
    public int processPendingDeliveries() {
        return processPendingDeliveries(clock.instant());
    }

    @Transactional
    public int processPendingDeliveries(Instant nowInstant) {
        OffsetDateTime now = OffsetDateTime.ofInstant(nowInstant, ZoneOffset.UTC);
        int batchSize = Math.max(1, properties.getWorker().getBatchSize());

        List<NotifyDelivery> due = dataManager.load(NotifyDelivery.class)
                .query("select e from jntf_NotifyDelivery e "
                        + "where e.status in :statuses and (e.nextAttemptAt is null or e.nextAttemptAt <= :now) "
                        + "order by e.createdAt asc")
                .parameter("statuses", List.of(DeliveryStatus.PENDING.name(), DeliveryStatus.RETRY_SCHEDULED.name()))
                .parameter("now", now)
                .maxResults(batchSize)
                .list();

        for (NotifyDelivery delivery : due) {
            deliverSingle(delivery, nowInstant);
        }
        return due.size();
    }

    public List<NotifyDelivery> listDeliveries(String tenantId, String recipientId, int limit) {
        Objects.requireNonNull(recipientId, "recipientId must not be null");
        int maxResults = limit <= 0 ? 50 : Math.min(limit, 500);
        String jpql = tenantId == null
                ? "select e from jntf_NotifyDelivery e where e.tenantId is null and e.recipientId = :recipientId order by e.createdAt desc"
                : "select e from jntf_NotifyDelivery e where e.tenantId = :tenantId and e.recipientId = :recipientId order by e.createdAt desc";
        var loader = dataManager.load(NotifyDelivery.class)
                .query(jpql)
                .parameter("recipientId", recipientId)
                .maxResults(maxResults);
        if (tenantId != null) {
            loader.parameter("tenantId", tenantId);
        }
        return loader.list();
    }

    Duration calculateBackoff(int attemptCount) {
        JmixNotifyProperties.Retry retry = properties.getRetry();
        Duration initial = retry.getInitialDelay();
        Duration max = retry.getMaxDelay();
        int shift = Math.min(Math.max(0, attemptCount - 1), 20);
        long multiplier = 1L << shift;
        long millis;
        try {
            millis = Math.multiplyExact(initial.toMillis(), multiplier);
        } catch (ArithmeticException ex) {
            millis = max.toMillis();
        }
        return Duration.ofMillis(Math.min(millis, max.toMillis()));
    }

    private void deliverSingle(NotifyDelivery delivery, Instant nowInstant) {
        OffsetDateTime now = OffsetDateTime.ofInstant(nowInstant, ZoneOffset.UTC);
        NotificationChannel channel = channelsById.get(delivery.getChannelId());
        if (channel == null) {
            delivery.setStatus(DeliveryStatus.FAILED);
            delivery.setLastError("No NotificationChannel bean registered for channel '" + delivery.getChannelId() + "'");
            delivery.setNextAttemptAt(null);
            delivery.setUpdatedAt(now);
            dataManager.save(delivery);
            return;
        }

        if (channel.isExternal()
                && (delivery.getRecipientAddress() == null || delivery.getRecipientAddress().isBlank())
                && !channel.allowsMissingRecipientAddress()) {
            delivery.setStatus(DeliveryStatus.NO_ADDRESS);
            delivery.setNextAttemptAt(null);
            delivery.setUpdatedAt(now);
            dataManager.save(delivery);
            return;
        }

        RenderedNotification rendered = new RenderedNotification(
                delivery.getId(),
                delivery.getTenantId(),
                delivery.getRecipientId(),
                delivery.getEventType(),
                delivery.getChannelId(),
                delivery.getTitle(),
                delivery.getRenderedBody(),
                delivery.getActionUrl(),
                delivery.getIdempotencyKey());

        int attempts = (delivery.getAttemptCount() == null ? 0 : delivery.getAttemptCount()) + 1;
        delivery.setAttemptCount(attempts);

        ChannelDeliveryResult result;
        try {
            result = channel.send(rendered, delivery.getRecipientAddress());
        } catch (Exception ex) {
            log.warn("Unexpected exception sending delivery {} on channel {}: {}",
                    delivery.getId(), delivery.getChannelId(), ex.getMessage(), ex);
            result = ChannelDeliveryResult.retryableFailure("Unexpected channel exception: " + ex.getMessage());
        }

        if (result instanceof ChannelDeliveryResult.Sent sent) {
            delivery.setStatus(DeliveryStatus.SENT);
            delivery.setExternalMessageId(sent.externalMessageId());
            delivery.setLastError(null);
            delivery.setNextAttemptAt(null);
            delivery.setSentAt(now);
        } else if (result instanceof ChannelDeliveryResult.PermanentFailure permanent) {
            delivery.setStatus(DeliveryStatus.FAILED);
            delivery.setLastError(truncate(permanent.errorMessage()));
            delivery.setNextAttemptAt(null);
        } else if (result instanceof ChannelDeliveryResult.RetryableFailure retryable) {
            delivery.setLastError(truncate(retryable.errorMessage()));
            int maxAttempts = Math.max(1, properties.getRetry().getMaxAttempts());
            if (attempts >= maxAttempts) {
                delivery.setStatus(DeliveryStatus.FAILED);
                delivery.setNextAttemptAt(null);
            } else {
                Duration delay = calculateBackoff(attempts);
                delivery.setStatus(DeliveryStatus.RETRY_SCHEDULED);
                delivery.setNextAttemptAt(OffsetDateTime.ofInstant(nowInstant.plus(delay), ZoneOffset.UTC));
            }
        }
        delivery.setUpdatedAt(now);
        dataManager.save(delivery);
    }

    private static String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() > 1900 ? value.substring(0, 1900) : value;
    }
}
