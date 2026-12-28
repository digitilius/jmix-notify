// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Registry of declared {@link NotificationEventType} definitions.
 * Hosts may register event types programmatically or expose {@link NotificationEventType} Spring beans.
 */
@Component
public class NotificationEventTypeRegistry {

    private final Map<String, NotificationEventType> types = new ConcurrentHashMap<>();

    public NotificationEventTypeRegistry(List<NotificationEventType> beanTypes) {
        if (beanTypes != null) {
            for (NotificationEventType type : beanTypes) {
                register(type);
            }
        }
    }

    public void register(NotificationEventType type) {
        types.put(type.code(), type);
    }

    public Optional<NotificationEventType> find(String code) {
        return Optional.ofNullable(types.get(code));
    }

    public Collection<NotificationEventType> findAll() {
        return Collections.unmodifiableCollection(types.values());
    }

    public void clear() {
        types.clear();
    }
}
