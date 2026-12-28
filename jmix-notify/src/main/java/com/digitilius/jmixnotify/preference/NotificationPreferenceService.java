// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.preference;

import com.digitilius.jmixnotify.entity.NotifyChannelBinding;
import com.digitilius.jmixnotify.entity.NotifyQuietHours;
import com.digitilius.jmixnotify.entity.NotifyUserPreference;
import io.jmix.core.UnconstrainedDataManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages user channel bindings, event-type channel subscriptions, and quiet-hours schedules.
 */
@Service
public class NotificationPreferenceService {

    private final UnconstrainedDataManager dataManager;
    private final Clock clock;

    public NotificationPreferenceService(UnconstrainedDataManager dataManager, Clock clock) {
        this.dataManager = dataManager;
        this.clock = clock;
    }

    @Transactional
    public NotifyChannelBinding bindChannel(String tenantId, String userId, String channelId, String externalAddress) {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(channelId, "channelId must not be null");
        Objects.requireNonNull(externalAddress, "externalAddress must not be null");
        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);

        Optional<NotifyChannelBinding> existing = findBindingEntity(tenantId, userId, channelId);
        NotifyChannelBinding binding = existing.orElseGet(() -> {
            NotifyChannelBinding created = dataManager.create(NotifyChannelBinding.class);
            created.setTenantId(tenantId);
            created.setUserId(userId);
            created.setChannelId(channelId);
            created.setCreatedAt(now);
            return created;
        });
        binding.setExternalAddress(externalAddress);
        binding.setActive(Boolean.TRUE);
        binding.setUpdatedAt(now);
        return dataManager.save(binding);
    }

    @Transactional
    public void unbindChannel(String tenantId, String userId, String channelId) {
        findBindingEntity(tenantId, userId, channelId).ifPresent(binding -> {
            binding.setActive(Boolean.FALSE);
            binding.setUpdatedAt(OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC));
            dataManager.save(binding);
        });
    }

    @Transactional
    public int deactivateByExternalAddress(String channelId, String externalAddress) {
        Objects.requireNonNull(channelId, "channelId must not be null");
        Objects.requireNonNull(externalAddress, "externalAddress must not be null");
        List<NotifyChannelBinding> bindings = dataManager.load(NotifyChannelBinding.class)
                .query("select e from jntf_NotifyChannelBinding e where e.channelId = :channelId and e.externalAddress = :addr and e.active = true")
                .parameter("channelId", channelId)
                .parameter("addr", externalAddress)
                .list();
        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        for (NotifyChannelBinding binding : bindings) {
            binding.setActive(Boolean.FALSE);
            binding.setUpdatedAt(now);
            dataManager.save(binding);
        }
        return bindings.size();
    }

    public Optional<String> findActiveAddress(String tenantId, String userId, String channelId) {
        return findBindingEntity(tenantId, userId, channelId)
                .filter(b -> Boolean.TRUE.equals(b.getActive()))
                .map(NotifyChannelBinding::getExternalAddress)
                .filter(addr -> !addr.isBlank());
    }

    private Optional<NotifyChannelBinding> findBindingEntity(String tenantId, String userId, String channelId) {
        String jpql = tenantId == null
                ? "select e from jntf_NotifyChannelBinding e where e.tenantId is null and e.userId = :userId and e.channelId = :channelId"
                : "select e from jntf_NotifyChannelBinding e where e.tenantId = :tenantId and e.userId = :userId and e.channelId = :channelId";
        var loader = dataManager.load(NotifyChannelBinding.class)
                .query(jpql)
                .parameter("userId", userId)
                .parameter("channelId", channelId);
        if (tenantId != null) {
            loader.parameter("tenantId", tenantId);
        }
        return loader.optional();
    }

    @Transactional
    public NotifyUserPreference setChannelEnabled(
            String tenantId, String userId, String eventType, String channelId, boolean enabled) {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(eventType, "eventType must not be null");
        Objects.requireNonNull(channelId, "channelId must not be null");

        NotifyUserPreference pref = findPreferenceEntity(tenantId, userId, eventType, channelId)
                .orElseGet(() -> {
                    NotifyUserPreference created = dataManager.create(NotifyUserPreference.class);
                    created.setTenantId(tenantId);
                    created.setUserId(userId);
                    created.setEventType(eventType);
                    created.setChannelId(channelId);
                    return created;
                });
        pref.setEnabled(enabled);
        return dataManager.save(pref);
    }

    public boolean isChannelEnabled(
            String tenantId, String userId, String eventType, String channelId, boolean allowUserOptOut) {
        if (!allowUserOptOut) {
            return true;
        }
        return findPreferenceEntity(tenantId, userId, eventType, channelId)
                .map(pref -> Boolean.TRUE.equals(pref.getEnabled()))
                .orElse(true);
    }

    private Optional<NotifyUserPreference> findPreferenceEntity(
            String tenantId, String userId, String eventType, String channelId) {
        String jpql = tenantId == null
                ? "select e from jntf_NotifyUserPreference e where e.tenantId is null and e.userId = :userId and e.eventType = :eventType and e.channelId = :channelId"
                : "select e from jntf_NotifyUserPreference e where e.tenantId = :tenantId and e.userId = :userId and e.eventType = :eventType and e.channelId = :channelId";
        var loader = dataManager.load(NotifyUserPreference.class)
                .query(jpql)
                .parameter("userId", userId)
                .parameter("eventType", eventType)
                .parameter("channelId", channelId);
        if (tenantId != null) {
            loader.parameter("tenantId", tenantId);
        }
        return loader.optional();
    }

    @Transactional
    public NotifyQuietHours setQuietHours(
            String tenantId, String userId, boolean enabled, LocalTime startTime, LocalTime endTime, ZoneId zoneId) {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(startTime, "startTime must not be null");
        Objects.requireNonNull(endTime, "endTime must not be null");
        Objects.requireNonNull(zoneId, "zoneId must not be null");

        NotifyQuietHours qh = findQuietHoursEntity(tenantId, userId).orElseGet(() -> {
            NotifyQuietHours created = dataManager.create(NotifyQuietHours.class);
            created.setTenantId(tenantId);
            created.setUserId(userId);
            return created;
        });
        qh.setEnabled(enabled);
        qh.setStartTime(startTime.toString());
        qh.setEndTime(endTime.toString());
        qh.setZoneId(zoneId.getId());
        return dataManager.save(qh);
    }

    /**
     * If {@code now} falls inside the user's configured quiet hours, returns the instant when quiet hours end;
     * otherwise returns {@link Optional#empty()}.
     */
    public Optional<Instant> nextAllowedDeliveryTime(String tenantId, String userId, Instant now) {
        Optional<NotifyQuietHours> qhOpt = findQuietHoursEntity(tenantId, userId)
                .filter(qh -> Boolean.TRUE.equals(qh.getEnabled()));
        if (qhOpt.isEmpty()) {
            return Optional.empty();
        }
        NotifyQuietHours qh = qhOpt.get();
        ZoneId zone = ZoneId.of(qh.getZoneId());
        LocalTime start = LocalTime.parse(qh.getStartTime());
        LocalTime end = LocalTime.parse(qh.getEndTime());
        if (start.equals(end)) {
            return Optional.empty();
        }

        ZonedDateTime zonedNow = now.atZone(zone);
        LocalTime current = zonedNow.toLocalTime();
        LocalDate today = zonedNow.toLocalDate();

        if (start.isBefore(end)) {
            // Same-day window, e.g. 13:00 - 15:00
            if (!current.isBefore(start) && current.isBefore(end)) {
                return Optional.of(ZonedDateTime.of(today, end, zone).toInstant());
            }
        } else {
            // Overnight window, e.g. 22:00 - 08:00
            if (!current.isBefore(start)) {
                return Optional.of(ZonedDateTime.of(today.plusDays(1), end, zone).toInstant());
            }
            if (current.isBefore(end)) {
                return Optional.of(ZonedDateTime.of(today, end, zone).toInstant());
            }
        }
        return Optional.empty();
    }

    private Optional<NotifyQuietHours> findQuietHoursEntity(String tenantId, String userId) {
        String jpql = tenantId == null
                ? "select e from jntf_NotifyQuietHours e where e.tenantId is null and e.userId = :userId"
                : "select e from jntf_NotifyQuietHours e where e.tenantId = :tenantId and e.userId = :userId";
        var loader = dataManager.load(NotifyQuietHours.class)
                .query(jpql)
                .parameter("userId", userId);
        if (tenantId != null) {
            loader.parameter("tenantId", tenantId);
        }
        return loader.optional();
    }
}
