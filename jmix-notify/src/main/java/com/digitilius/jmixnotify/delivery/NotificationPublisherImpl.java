// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.delivery;

import com.digitilius.jmixnotify.NotificationEventType;
import com.digitilius.jmixnotify.NotificationEventTypeRegistry;
import com.digitilius.jmixnotify.NotificationPublisher;
import com.digitilius.jmixnotify.NotificationRequest;
import com.digitilius.jmixnotify.channel.NotificationChannel;
import com.digitilius.jmixnotify.entity.DeliveryStatus;
import com.digitilius.jmixnotify.entity.NotifyDelivery;
import com.digitilius.jmixnotify.preference.NotificationPreferenceService;
import com.digitilius.jmixnotify.spi.NotificationHostSpi;
import com.digitilius.jmixnotify.spi.NotificationRecipient;
import com.digitilius.jmixnotify.spi.NotificationRecipientResolver;
import com.digitilius.jmixnotify.template.FreeMarkerTemplateRenderer;
import com.digitilius.jmixnotify.template.NotificationTemplate;
import com.digitilius.jmixnotify.template.NotificationTemplateException;
import com.digitilius.jmixnotify.template.NotificationTemplateResolver;
import io.jmix.core.UnconstrainedDataManager;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Default {@link NotificationPublisher} implementing the transactional outbox pattern:
 * delivery records are written inside the host's transaction (rolling back with it on failure),
 * and asynchronous dispatch is triggered strictly after commit.
 */
@Service
public class NotificationPublisherImpl implements NotificationPublisher {

    private final NotificationEventTypeRegistry eventTypeRegistry;
    private final NotificationRecipientResolver recipientResolver;
    private final NotificationTemplateResolver templateResolver;
    private final FreeMarkerTemplateRenderer templateRenderer;
    private final NotificationPreferenceService preferenceService;
    private final NotificationHostSpi hostSpi;
    private final UnconstrainedDataManager dataManager;
    private final NotificationDeliveryWorker deliveryWorker;
    private final Map<String, NotificationChannel> channelsById;
    private final Clock clock;

    public NotificationPublisherImpl(
            NotificationEventTypeRegistry eventTypeRegistry,
            NotificationRecipientResolver recipientResolver,
            NotificationTemplateResolver templateResolver,
            FreeMarkerTemplateRenderer templateRenderer,
            NotificationPreferenceService preferenceService,
            NotificationHostSpi hostSpi,
            UnconstrainedDataManager dataManager,
            NotificationDeliveryWorker deliveryWorker,
            List<NotificationChannel> channels,
            Clock clock) {
        this.eventTypeRegistry = eventTypeRegistry;
        this.recipientResolver = recipientResolver;
        this.templateResolver = templateResolver;
        this.templateRenderer = templateRenderer;
        this.preferenceService = preferenceService;
        this.hostSpi = hostSpi;
        this.dataManager = dataManager;
        this.deliveryWorker = deliveryWorker;
        this.channelsById = new LinkedHashMap<>();
        if (channels != null) {
            for (NotificationChannel channel : channels) {
                this.channelsById.put(channel.getChannelId(), channel);
            }
        }
        this.clock = clock;
    }

    @Override
    @Transactional
    public List<NotifyDelivery> publish(NotificationRequest request) {
        Objects.requireNonNull(request, "request must not be null");

        Optional<NotificationEventType> eventTypeOpt = eventTypeRegistry.find(request.eventType());
        boolean allowUserOptOut = eventTypeOpt.map(NotificationEventType::allowUserOptOut).orElse(true);

        List<String> targetChannels = !request.channelsOverride().isEmpty()
                ? request.channelsOverride()
                : eventTypeOpt.map(NotificationEventType::defaultChannels).orElse(List.of());
        if (targetChannels.isEmpty()) {
            return List.of();
        }

        List<NotificationRecipient> recipients = recipientResolver.resolve(request);
        if (recipients == null || recipients.isEmpty()) {
            return List.of();
        }

        Instant nowInstant = clock.instant();
        OffsetDateTime now = OffsetDateTime.ofInstant(nowInstant, ZoneOffset.UTC);
        String resolvedActionUrl = resolveActionUrl(request.tenantId(), request.actionUrl());
        List<NotifyDelivery> created = new ArrayList<>();
        boolean hasImmediateWork = false;

        for (NotificationRecipient recipient : recipients) {
            // Strict tenant boundary: never deliver an event to a recipient belonging to another tenant.
            if (!Objects.equals(request.tenantId(), recipient.tenantId())) {
                continue;
            }
            Locale locale = recipient.locale() != null ? recipient.locale() : request.locale();

            for (String channelId : targetChannels) {
                if (!preferenceService.isChannelEnabled(
                        request.tenantId(), recipient.recipientId(), request.eventType(), channelId, allowUserOptOut)) {
                    continue;
                }

                if (isDuplicate(request.idempotencyKey(), recipient.recipientId(), channelId)) {
                    continue;
                }

                NotificationTemplate template = templateResolver
                        .resolve(request.eventType(), channelId, locale)
                        .orElseThrow(() -> new NotificationTemplateException(
                                "No notification template found for eventType='" + request.eventType()
                                        + "', channel='" + channelId + "'"));
                FreeMarkerTemplateRenderer.RenderedContent rendered =
                        templateRenderer.render(template, request.payload(), locale);

                NotificationChannel channel = channelsById.get(channelId);
                boolean external = channel == null || channel.isExternal();
                String recipientAddress = external ? resolveRecipientAddress(request.tenantId(), recipient, channelId) : null;

                NotifyDelivery delivery = dataManager.create(NotifyDelivery.class);
                delivery.setTenantId(request.tenantId());
                delivery.setRecipientId(recipient.recipientId());
                delivery.setEventType(request.eventType());
                delivery.setChannelId(channelId);
                delivery.setTitle(rendered.title());
                delivery.setRenderedBody(rendered.body());
                delivery.setActionUrl(resolvedActionUrl);
                delivery.setRecipientAddress(recipientAddress);
                delivery.setIdempotencyKey(blankToNull(request.idempotencyKey()));
                delivery.setAttemptCount(0);
                delivery.setCreatedAt(now);
                delivery.setUpdatedAt(now);

                if (external && (recipientAddress == null || recipientAddress.isBlank())
                        && (channel == null || !channel.allowsMissingRecipientAddress())) {
                    delivery.setStatus(DeliveryStatus.NO_ADDRESS);
                    delivery.setNextAttemptAt(null);
                } else if (external) {
                    Optional<Instant> deferredUntil = preferenceService.nextAllowedDeliveryTime(
                            request.tenantId(), recipient.recipientId(), nowInstant);
                    if (deferredUntil.isPresent()) {
                        delivery.setStatus(DeliveryStatus.RETRY_SCHEDULED);
                        delivery.setNextAttemptAt(OffsetDateTime.ofInstant(deferredUntil.get(), ZoneOffset.UTC));
                    } else {
                        delivery.setStatus(DeliveryStatus.PENDING);
                        delivery.setNextAttemptAt(now);
                        hasImmediateWork = true;
                    }
                } else {
                    delivery.setStatus(DeliveryStatus.PENDING);
                    delivery.setNextAttemptAt(now);
                    hasImmediateWork = true;
                }

                created.add(dataManager.save(delivery));
            }
        }

        if (hasImmediateWork) {
            schedulePostCommitDispatch();
        }
        return created;
    }

    private void schedulePostCommitDispatch() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    deliveryWorker.triggerAsyncDispatch();
                }
            });
        } else {
            deliveryWorker.triggerAsyncDispatch();
        }
    }

    private boolean isDuplicate(String idempotencyKey, String recipientId, String channelId) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return false;
        }
        Long count = dataManager.loadValue(
                        "select count(e) from jntf_NotifyDelivery e "
                                + "where e.idempotencyKey = :key and e.recipientId = :recipientId and e.channelId = :channelId",
                        Long.class)
                .parameter("key", idempotencyKey)
                .parameter("recipientId", recipientId)
                .parameter("channelId", channelId)
                .one();
        return count > 0;
    }

    private String resolveRecipientAddress(String tenantId, NotificationRecipient recipient, String channelId) {
        String inline = recipient.channelAddresses().get(channelId);
        if (inline != null && !inline.isBlank()) {
            return inline;
        }
        return preferenceService.findActiveAddress(tenantId, recipient.recipientId(), channelId).orElse(null);
    }

    private String resolveActionUrl(String tenantId, String actionUrl) {
        if (actionUrl == null || actionUrl.isBlank()) {
            return null;
        }
        if (actionUrl.startsWith("http://") || actionUrl.startsWith("https://")) {
            return actionUrl;
        }
        return hostSpi.baseActionUrl(tenantId)
                .filter(base -> !base.isBlank())
                .map(base -> {
                    String normalizedBase = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
                    String normalizedPath = actionUrl.startsWith("/") ? actionUrl : "/" + actionUrl;
                    return normalizedBase + normalizedPath;
                })
                .orElse(actionUrl);
    }

    private static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value;
    }
}
