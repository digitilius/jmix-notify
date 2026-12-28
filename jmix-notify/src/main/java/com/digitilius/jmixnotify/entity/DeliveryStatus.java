// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.entity;

import io.jmix.core.metamodel.datatype.EnumClass;

/**
 * Lifecycle state of a notification delivery record.
 */
public enum DeliveryStatus implements EnumClass<String> {
    PENDING("PENDING"),
    SENT("SENT"),
    RETRY_SCHEDULED("RETRY_SCHEDULED"),
    FAILED("FAILED"),
    NO_ADDRESS("NO_ADDRESS"),
    SKIPPED("SKIPPED");

    private final String id;

    DeliveryStatus(String id) {
        this.id = id;
    }

    @Override
    public String getId() {
        return id;
    }

    public static DeliveryStatus fromId(String id) {
        for (DeliveryStatus value : DeliveryStatus.values()) {
            if (value.getId().equals(id)) {
                return value;
            }
        }
        return null;
    }
}
