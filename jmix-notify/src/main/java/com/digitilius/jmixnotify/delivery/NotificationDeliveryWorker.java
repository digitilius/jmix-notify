// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.delivery;

import com.digitilius.jmixnotify.JmixNotifyProperties;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Background worker that drains due notification deliveries asynchronously after commit
 * and on a configurable polling interval.
 */
@Component
public class NotificationDeliveryWorker {

    private static final Logger log = LoggerFactory.getLogger(NotificationDeliveryWorker.class);

    private final NotificationDeliveryService deliveryService;
    private final JmixNotifyProperties properties;
    private final ExecutorService executor;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public NotificationDeliveryWorker(NotificationDeliveryService deliveryService, JmixNotifyProperties properties) {
        this.deliveryService = deliveryService;
        this.properties = properties;
        this.executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "jmix-notify-delivery");
            t.setDaemon(true);
            return t;
        });
    }

    /**
     * Triggers an asynchronous drain of pending deliveries if the worker is enabled.
     */
    public void triggerAsyncDispatch() {
        if (!properties.getWorker().isEnabled()) {
            return;
        }
        executor.submit(this::drainSafely);
    }

    @Scheduled(fixedDelayString = "${jmix.notify.worker.poll-interval:PT5S}")
    public void scheduledPoll() {
        if (!properties.getWorker().isEnabled()) {
            return;
        }
        drainSafely();
    }

    private void drainSafely() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        try {
            deliveryService.processPendingDeliveries();
        } catch (Exception ex) {
            log.warn("Error processing pending notification deliveries: {}", ex.getMessage(), ex);
        } finally {
            running.set(false);
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }
}
