// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.max;

import com.digitilius.jmixnotify.JmixNotifyProperties;
import com.digitilius.jmixnotify.channel.MaxNotificationChannel;
import com.digitilius.jmixnotify.entity.NotifyLinkToken;
import com.digitilius.jmixnotify.preference.NotificationPreferenceService;
import io.jmix.core.UnconstrainedDataManager;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Issues opaque one-time deep links for binding a user's Max messenger account
 * ({@code https://max.ru/<bot>?start=<token>}) and processes {@code bot_started} / {@code bot_stopped} callbacks.
 */
@Service
public class MaxAccountLinkingService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UnconstrainedDataManager dataManager;
    private final NotificationPreferenceService preferenceService;
    private final JmixNotifyProperties properties;
    private final Clock clock;

    public MaxAccountLinkingService(
            UnconstrainedDataManager dataManager,
            NotificationPreferenceService preferenceService,
            JmixNotifyProperties properties,
            Clock clock) {
        this.dataManager = dataManager;
        this.preferenceService = preferenceService;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Creates a single-use opaque start token (at most 128 characters, never exposing the user id)
     * and returns the token plus full deep link URL.
     */
    @Transactional
    public MaxLinkOffer createLinkOffer(String tenantId, String userId) {
        Objects.requireNonNull(userId, "userId must not be null");
        byte[] bytes = new byte[24];
        SECURE_RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        OffsetDateTime expiresAt = now.plus(properties.getMax().getLinkTokenTtl());

        NotifyLinkToken entity = dataManager.create(NotifyLinkToken.class);
        entity.setToken(token);
        entity.setTenantId(tenantId);
        entity.setUserId(userId);
        entity.setChannelId(MaxNotificationChannel.CHANNEL_ID);
        entity.setCreatedAt(now);
        entity.setExpiresAt(expiresAt);
        dataManager.save(entity);

        String botUsername = properties.getMax().getBotUsername();
        String url = (botUsername == null || botUsername.isBlank())
                ? "https://max.ru/?start=" + token
                : "https://max.ru/" + botUsername + "?start=" + token;
        return new MaxLinkOffer(token, url, expiresAt);
    }

    /**
     * Handles a {@code bot_started} update by validating the one-time token and binding the Max user id.
     *
     * @return {@code true} if the token was valid, unused, and not expired
     */
    @Transactional
    public boolean handleBotStarted(String startToken, String maxUserId) {
        if (startToken == null || startToken.isBlank() || maxUserId == null || maxUserId.isBlank()) {
            return false;
        }
        Optional<NotifyLinkToken> tokenOpt = dataManager.load(NotifyLinkToken.class)
                .query("select e from jntf_NotifyLinkToken e where e.token = :token and e.channelId = :channelId")
                .parameter("token", startToken)
                .parameter("channelId", MaxNotificationChannel.CHANNEL_ID)
                .optional();
        if (tokenOpt.isEmpty()) {
            return false;
        }
        NotifyLinkToken linkToken = tokenOpt.get();
        OffsetDateTime now = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        if (linkToken.getUsedAt() != null || !linkToken.getExpiresAt().isAfter(now)) {
            return false;
        }
        linkToken.setUsedAt(now);
        dataManager.save(linkToken);

        preferenceService.bindChannel(
                linkToken.getTenantId(),
                linkToken.getUserId(),
                MaxNotificationChannel.CHANNEL_ID,
                maxUserId);
        return true;
    }

    /**
     * Handles a {@code bot_stopped} update by deactivating all bindings for the given Max user id.
     */
    @Transactional
    public int handleBotStopped(String maxUserId) {
        if (maxUserId == null || maxUserId.isBlank()) {
            return 0;
        }
        return preferenceService.deactivateByExternalAddress(MaxNotificationChannel.CHANNEL_ID, maxUserId);
    }

    public record MaxLinkOffer(String token, String deepLinkUrl, OffsetDateTime expiresAt) {
    }
}
