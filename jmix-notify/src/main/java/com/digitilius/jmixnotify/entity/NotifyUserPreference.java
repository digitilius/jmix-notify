// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.entity;

import io.jmix.core.entity.annotation.JmixGeneratedValue;
import io.jmix.core.metamodel.annotation.JmixEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * Per-user opt-in or opt-out preference for an event type and delivery channel.
 */
@JmixEntity
@Entity(name = "jntf_NotifyUserPreference")
@Table(name = "JNTF_USER_PREFERENCE")
public class NotifyUserPreference {

    @JmixGeneratedValue
    @Id
    @Column(name = "ID", nullable = false)
    private UUID id;

    @Column(name = "TENANT_ID")
    private String tenantId;

    @Column(name = "USER_ID", nullable = false)
    private String userId;

    @Column(name = "EVENT_TYPE", nullable = false)
    private String eventType;

    @Column(name = "CHANNEL_ID", nullable = false, length = 64)
    private String channelId;

    @Column(name = "ENABLED", nullable = false)
    private Boolean enabled = Boolean.TRUE;

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getTenantId() {
        return tenantId;
    }

    public void setTenantId(String tenantId) {
        this.tenantId = tenantId;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public String getChannelId() {
        return channelId;
    }

    public void setChannelId(String channelId) {
        this.channelId = channelId;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }
}
