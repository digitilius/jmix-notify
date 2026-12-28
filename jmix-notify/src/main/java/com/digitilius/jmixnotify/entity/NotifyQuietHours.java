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
 * Quiet-hours window for a user: external channels are deferred until the window ends,
 * while in-app notifications remain immediate.
 */
@JmixEntity
@Entity(name = "jntf_NotifyQuietHours")
@Table(name = "JNTF_QUIET_HOURS")
public class NotifyQuietHours {

    @JmixGeneratedValue
    @Id
    @Column(name = "ID", nullable = false)
    private UUID id;

    @Column(name = "TENANT_ID")
    private String tenantId;

    @Column(name = "USER_ID", nullable = false)
    private String userId;

    @Column(name = "ENABLED", nullable = false)
    private Boolean enabled = Boolean.FALSE;

    @Column(name = "START_TIME", nullable = false, length = 8)
    private String startTime;

    @Column(name = "END_TIME", nullable = false, length = 8)
    private String endTime;

    @Column(name = "ZONE_ID", nullable = false, length = 64)
    private String zoneId;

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

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public String getStartTime() {
        return startTime;
    }

    public void setStartTime(String startTime) {
        this.startTime = startTime;
    }

    public String getEndTime() {
        return endTime;
    }

    public void setEndTime(String endTime) {
        this.endTime = endTime;
    }

    public String getZoneId() {
        return zoneId;
    }

    public void setZoneId(String zoneId) {
        this.zoneId = zoneId;
    }
}
