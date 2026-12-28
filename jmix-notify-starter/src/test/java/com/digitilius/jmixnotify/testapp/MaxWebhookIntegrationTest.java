// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.testapp;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitilius.jmixnotify.channel.MaxNotificationChannel;
import com.digitilius.jmixnotify.entity.NotifyChannelBinding;
import com.digitilius.jmixnotify.entity.NotifyLinkToken;
import com.digitilius.jmixnotify.max.MaxAccountLinkingService;
import com.digitilius.jmixnotify.max.MaxWebhookController;
import com.digitilius.jmixnotify.preference.NotificationPreferenceService;
import io.jmix.core.UnconstrainedDataManager;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

@SpringBootTest
class MaxWebhookIntegrationTest {

    @Autowired
    MaxAccountLinkingService linkingService;

    @Autowired
    MaxWebhookController webhookController;

    @Autowired
    NotificationPreferenceService preferenceService;

    @Autowired
    MutableClock clock;

    @Autowired
    UnconstrainedDataManager dataManager;

    @BeforeEach
    void setUp() {
        clock.setInstant(Instant.parse("2026-12-28T12:00:00Z"));
        for (NotifyChannelBinding b : dataManager.load(NotifyChannelBinding.class).all().list()) {
            dataManager.remove(b);
        }
        for (NotifyLinkToken t : dataManager.load(NotifyLinkToken.class).all().list()) {
            dataManager.remove(t);
        }
    }

    @Test
    void rejectsMissingOrInvalidWebhookSecret() {
        String body = "{\"update_type\":\"bot_started\",\"payload\":\"abc\",\"user\":{\"user_id\":\"42\"}}";

        assertThat(webhookController.handleWebhook(null, body).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(webhookController.handleWebhook("wrong-secret", body).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void linksOnBotStartedRejectsReplayAndUnlinksOnBotStopped() {
        MaxAccountLinkingService.MaxLinkOffer offer = linkingService.createLinkOffer("alpha", "alice");
        assertThat(offer.token().length()).isLessThanOrEqualTo(128);
        assertThat(offer.token()).doesNotContain("alice");
        assertThat(offer.deepLinkUrl()).isEqualTo("https://max.ru/notify_demo_bot?start=" + offer.token());

        String startedPayload = "{\"update_type\":\"bot_started\",\"payload\":\"" + offer.token()
                + "\",\"user\":{\"user_id\":\"max-u-777\"}}";
        ResponseEntity<Map<String, Object>> first = webhookController.handleWebhook("super-secret-value", startedPayload);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(first.getBody()).containsEntry("linked", true);
        assertThat(preferenceService.findActiveAddress("alpha", "alice", MaxNotificationChannel.CHANNEL_ID))
                .contains("max-u-777");

        // Replay of the same one-time token must not re-link.
        ResponseEntity<Map<String, Object>> replay = webhookController.handleWebhook("super-secret-value", startedPayload);
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(replay.getBody()).containsEntry("linked", false);

        // bot_stopped deactivates the binding.
        String stoppedPayload = "{\"update_type\":\"bot_stopped\",\"user\":{\"user_id\":\"max-u-777\"}}";
        ResponseEntity<Map<String, Object>> stopped = webhookController.handleWebhook("super-secret-value", stoppedPayload);
        assertThat(stopped.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(stopped.getBody()).containsEntry("deactivated", 1);
        assertThat(preferenceService.findActiveAddress("alpha", "alice", MaxNotificationChannel.CHANNEL_ID)).isEmpty();
    }

    @Test
    void rejectsExpiredLinkToken() {
        MaxAccountLinkingService.MaxLinkOffer offer = linkingService.createLinkOffer("alpha", "alice");
        clock.advance(Duration.ofMinutes(31));

        String startedPayload = "{\"update_type\":\"bot_started\",\"payload\":\"" + offer.token()
                + "\",\"user\":{\"user_id\":\"max-u-888\"}}";
        ResponseEntity<Map<String, Object>> response = webhookController.handleWebhook("super-secret-value", startedPayload);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("linked", false);
        assertThat(preferenceService.findActiveAddress("alpha", "alice", MaxNotificationChannel.CHANNEL_ID)).isEmpty();
    }
}
