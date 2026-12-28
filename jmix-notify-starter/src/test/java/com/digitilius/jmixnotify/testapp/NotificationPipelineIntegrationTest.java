// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.testapp;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitilius.jmixnotify.NotificationEventType;
import com.digitilius.jmixnotify.NotificationEventTypeRegistry;
import com.digitilius.jmixnotify.NotificationPublisher;
import com.digitilius.jmixnotify.NotificationRequest;
import com.digitilius.jmixnotify.channel.ChannelDeliveryResult;
import com.digitilius.jmixnotify.delivery.NotificationDeliveryService;
import com.digitilius.jmixnotify.delivery.NotificationRetentionService;
import com.digitilius.jmixnotify.entity.DeliveryStatus;
import com.digitilius.jmixnotify.entity.NotifyChannelBinding;
import com.digitilius.jmixnotify.entity.NotifyDelivery;
import com.digitilius.jmixnotify.entity.NotifyInboxItem;
import com.digitilius.jmixnotify.entity.NotifyLinkToken;
import com.digitilius.jmixnotify.entity.NotifyQuietHours;
import com.digitilius.jmixnotify.entity.NotifyUserPreference;
import com.digitilius.jmixnotify.inbox.InboxItemView;
import com.digitilius.jmixnotify.inbox.InboxRestController;
import com.digitilius.jmixnotify.inbox.InboxService;
import com.digitilius.jmixnotify.preference.NotificationPreferenceService;
import com.digitilius.jmixnotify.spi.NotificationActor;
import com.digitilius.jmixnotify.template.InMemoryNotificationTemplateResolver;
import com.digitilius.jmixnotify.template.NotificationTemplate;
import io.jmix.core.UnconstrainedDataManager;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
class NotificationPipelineIntegrationTest {

    @Autowired
    NotificationPublisher publisher;

    @Autowired
    NotificationDeliveryService deliveryService;

    @Autowired
    NotificationRetentionService retentionService;

    @Autowired
    NotificationEventTypeRegistry eventTypeRegistry;

    @Autowired
    InMemoryNotificationTemplateResolver templateResolver;

    @Autowired
    NotificationPreferenceService preferenceService;

    @Autowired
    InboxService inboxService;

    @Autowired
    InboxRestController inboxRestController;

    @Autowired
    TestApplication.TestHostSpi hostSpi;

    @Autowired
    TestApplication.RecordingInAppListener inAppListener;

    @Autowired
    TestApplication.StubExternalChannel stubChannel;

    @Autowired
    MutableClock clock;

    @Autowired
    UnconstrainedDataManager dataManager;

    @Autowired
    PlatformTransactionManager txManager;

    @BeforeEach
    void cleanState() {
        clock.setInstant(Instant.parse("2026-12-28T12:00:00Z"));
        hostSpi.setActor(null);
        inAppListener.clear();
        stubChannel.reset();
        eventTypeRegistry.clear();
        templateResolver.clear();

        deleteAll(NotifyDelivery.class);
        deleteAll(NotifyInboxItem.class);
        deleteAll(NotifyChannelBinding.class);
        deleteAll(NotifyUserPreference.class);
        deleteAll(NotifyQuietHours.class);
        deleteAll(NotifyLinkToken.class);

        eventTypeRegistry.register(NotificationEventType.of("task.assigned", List.of("in-app", "stub-ext"), true));
        eventTypeRegistry.register(NotificationEventType.of("security.alert", List.of("in-app", "stub-ext"), false));
        templateResolver.register(NotificationTemplate.of(
                "task.assigned", "*", "Task ${code}", "Assigned to ${assignee}: ${summary}"));
        templateResolver.register(NotificationTemplate.of(
                "security.alert", "*", "Security Alert", "Event: ${detail}"));
    }

    private <T> void deleteAll(Class<T> entityClass) {
        List<T> items = dataManager.load(entityClass).all().list();
        for (T item : items) {
            dataManager.remove(item);
        }
    }

    @Test
    void dispatchesMultiChannelPipelineAndInvokesInAppListener() {
        preferenceService.bindChannel("alpha", "alice", "stub-ext", "ext-alice-1");

        List<NotifyDelivery> created = publisher.publish(NotificationRequest.builder("task.assigned")
                .tenantId("alpha")
                .targetRecipient("alice")
                .payload(Map.of("code", "T-1", "assignee", "Alice", "summary", "Review spec"))
                .actionUrl("/tasks/T-1")
                .idempotencyKey("evt-1")
                .build());

        assertThat(created).hasSize(2);
        assertThat(deliveryService.processPendingDeliveries()).isEqualTo(2);

        List<InboxItemView> aliceInbox = inboxService.listItems("alpha", "alice", false, 10);
        assertThat(aliceInbox).hasSize(1);
        assertThat(aliceInbox.getFirst().title()).isEqualTo("Task T-1");
        assertThat(aliceInbox.getFirst().body()).isEqualTo("Assigned to Alice: Review spec");
        assertThat(aliceInbox.getFirst().actionUrl()).isEqualTo("https://app.example.com/alpha/tasks/T-1");

        assertThat(inAppListener.getReceived()).hasSize(1);
        assertThat(stubChannel.getSent()).hasSize(1);
        assertThat(stubChannel.getSent().getFirst().recipientAddress()).isEqualTo("ext-alice-1");

        // Tenant isolation: bob in beta sees nothing.
        assertThat(inboxService.listItems("beta", "bob", false, 10)).isEmpty();
        assertThat(inboxService.listItems("beta", "alice", false, 10)).isEmpty();
    }

    @Test
    void rollbackOfHostTransactionLeavesNoDeliveriesOrInboxItems() {
        preferenceService.bindChannel("alpha", "alice", "stub-ext", "ext-alice-1");

        TransactionTemplate tx = new TransactionTemplate(txManager);
        tx.executeWithoutResult(status -> {
            publisher.publish(NotificationRequest.builder("task.assigned")
                    .tenantId("alpha")
                    .targetRecipient("alice")
                    .payload(Map.of("code", "T-2", "assignee", "Alice", "summary", "Rolled back"))
                    .build());
            status.setRollbackOnly();
        });

        assertThat(deliveryService.processPendingDeliveries()).isZero();
        assertThat(deliveryService.listDeliveries("alpha", "alice", 10)).isEmpty();
        assertThat(inboxService.listItems("alpha", "alice", false, 10)).isEmpty();
        assertThat(stubChannel.getSent()).isEmpty();
    }

    @Test
    void deduplicatesByIdempotencyKey() {
        preferenceService.bindChannel("alpha", "alice", "stub-ext", "ext-alice-1");

        NotificationRequest req = NotificationRequest.builder("task.assigned")
                .tenantId("alpha")
                .targetRecipient("alice")
                .payload(Map.of("code", "T-3", "assignee", "Alice", "summary", "Once"))
                .idempotencyKey("dup-key-1")
                .build();

        assertThat(publisher.publish(req)).hasSize(2);
        assertThat(publisher.publish(req)).isEmpty();

        deliveryService.processPendingDeliveries();
        assertThat(inboxService.listItems("alpha", "alice", false, 10)).hasSize(1);
        assertThat(stubChannel.getSent()).hasSize(1);
    }

    @Test
    void missingExternalAddressIsMarkedNoAddressAndNotRetried() {
        publisher.publish(NotificationRequest.builder("task.assigned")
                .tenantId("alpha")
                .targetRecipient("alice")
                .payload(Map.of("code", "T-4", "assignee", "Alice", "summary", "No address"))
                .build());

        deliveryService.processPendingDeliveries();

        List<NotifyDelivery> deliveries = deliveryService.listDeliveries("alpha", "alice", 10);
        assertThat(deliveries).anySatisfy(d -> {
            assertThat(d.getChannelId()).isEqualTo("stub-ext");
            assertThat(d.getStatus()).isEqualTo(DeliveryStatus.NO_ADDRESS);
            assertThat(d.getAttemptCount()).isZero();
        });
        assertThat(stubChannel.getSent()).isEmpty();
        assertThat(inboxService.countUnread("alpha", "alice")).isEqualTo(1);
    }

    @Test
    void respectsUserOptOutAndMandatoryEventTypes() {
        preferenceService.bindChannel("alpha", "alice", "stub-ext", "ext-alice-1");
        preferenceService.setChannelEnabled("alpha", "alice", "task.assigned", "stub-ext", false);
        preferenceService.setChannelEnabled("alpha", "alice", "security.alert", "stub-ext", false);

        publisher.publish(NotificationRequest.builder("task.assigned")
                .tenantId("alpha")
                .targetRecipient("alice")
                .payload(Map.of("code", "T-5", "assignee", "Alice", "summary", "Opted out"))
                .build());
        publisher.publish(NotificationRequest.builder("security.alert")
                .tenantId("alpha")
                .targetRecipient("alice")
                .payload(Map.of("detail", "Key revoked"))
                .build());

        deliveryService.processPendingDeliveries();

        // Only security.alert reached stub-ext because security.alert disallows opt-out.
        assertThat(stubChannel.getSent()).hasSize(1);
        assertThat(stubChannel.getSent().getFirst().notification().eventType()).isEqualTo("security.alert");
        assertThat(inboxService.countUnread("alpha", "alice")).isEqualTo(2);
    }

    @Test
    void defersExternalChannelDuringQuietHoursWhileDeliveringInAppImmediately() {
        preferenceService.bindChannel("alpha", "alice", "stub-ext", "ext-alice-1");
        // Quiet hours 22:00 - 08:00 UTC; set clock to 23:00 UTC.
        preferenceService.setQuietHours("alpha", "alice", true, LocalTime.of(22, 0), LocalTime.of(8, 0), ZoneOffset.UTC);
        clock.setInstant(Instant.parse("2026-12-28T23:00:00Z"));

        publisher.publish(NotificationRequest.builder("task.assigned")
                .tenantId("alpha")
                .targetRecipient("alice")
                .payload(Map.of("code", "T-6", "assignee", "Alice", "summary", "Night event"))
                .build());

        // Only in-app is due immediately; stub-ext is deferred until 08:00 UTC next morning.
        assertThat(deliveryService.processPendingDeliveries()).isEqualTo(1);
        assertThat(inboxService.countUnread("alpha", "alice")).isEqualTo(1);
        assertThat(stubChannel.getSent()).isEmpty();

        // Advance to 08:01 UTC next morning -> stub-ext is now delivered.
        clock.setInstant(Instant.parse("2026-12-29T08:01:00Z"));
        assertThat(deliveryService.processPendingDeliveries()).isEqualTo(1);
        assertThat(stubChannel.getSent()).hasSize(1);
    }

    @Test
    void retriesWithExponentialBackoffAndStopsOnPermanentFailure() {
        preferenceService.bindChannel("alpha", "alice", "stub-ext", "ext-alice-1");
        stubChannel.planResult(ChannelDeliveryResult.retryableFailure("503 temporary"));
        stubChannel.planResult(ChannelDeliveryResult.sent("recovered-msg"));

        publisher.publish(NotificationRequest.builder("task.assigned")
                .tenantId("alpha")
                .targetRecipient("alice")
                .payload(Map.of("code", "T-7", "assignee", "Alice", "summary", "Retry me"))
                .channelsOverride(List.of("stub-ext"))
                .build());

        // Attempt 1 fails retryably -> scheduled +1 minute.
        deliveryService.processPendingDeliveries();
        NotifyDelivery afterFirst = deliveryService.listDeliveries("alpha", "alice", 10).getFirst();
        assertThat(afterFirst.getStatus()).isEqualTo(DeliveryStatus.RETRY_SCHEDULED);
        assertThat(afterFirst.getAttemptCount()).isEqualTo(1);

        // Before backoff elapses, nothing runs.
        clock.advance(Duration.ofSeconds(30));
        assertThat(deliveryService.processPendingDeliveries()).isZero();

        // After backoff elapses, attempt 2 succeeds.
        clock.advance(Duration.ofSeconds(35));
        assertThat(deliveryService.processPendingDeliveries()).isEqualTo(1);
        NotifyDelivery afterSecond = deliveryService.listDeliveries("alpha", "alice", 10).getFirst();
        assertThat(afterSecond.getStatus()).isEqualTo(DeliveryStatus.SENT);
        assertThat(afterSecond.getExternalMessageId()).isEqualTo("recovered-msg");

        // Permanent failure does not schedule any retry.
        stubChannel.planResult(ChannelDeliveryResult.permanentFailure("403 bot stopped"));
        publisher.publish(NotificationRequest.builder("task.assigned")
                .tenantId("alpha")
                .targetRecipient("alice")
                .payload(Map.of("code", "T-8", "assignee", "Alice", "summary", "Permanent fail"))
                .channelsOverride(List.of("stub-ext"))
                .build());

        deliveryService.processPendingDeliveries();
        NotifyDelivery perm = deliveryService.listDeliveries("alpha", "alice", 10).stream()
                .filter(d -> "Task T-8".equals(d.getTitle()))
                .findFirst()
                .orElseThrow();
        assertThat(perm.getStatus()).isEqualTo(DeliveryStatus.FAILED);
        assertThat(perm.getAttemptCount()).isEqualTo(1);
        assertThat(perm.getNextAttemptAt()).isNull();
    }

    @Test
    void retentionPurgesRecordsOlderThanConfiguredDays() {
        publisher.publish(NotificationRequest.builder("task.assigned")
                .tenantId("alpha")
                .targetRecipient("alice")
                .payload(Map.of("code", "OLD", "assignee", "Alice", "summary", "Old item"))
                .channelsOverride(List.of("in-app"))
                .build());
        deliveryService.processPendingDeliveries();

        // Advance 31 days and create a fresh item.
        clock.advance(Duration.ofDays(31));
        publisher.publish(NotificationRequest.builder("task.assigned")
                .tenantId("alpha")
                .targetRecipient("alice")
                .payload(Map.of("code", "NEW", "assignee", "Alice", "summary", "New item"))
                .channelsOverride(List.of("in-app"))
                .build());
        deliveryService.processPendingDeliveries();

        NotificationRetentionService.RetentionResult result = retentionService.purgeExpired();
        assertThat(result.deliveriesDeleted()).isEqualTo(1);
        assertThat(result.inboxItemsDeleted()).isEqualTo(1);
        assertThat(inboxService.listItems("alpha", "alice", false, 10))
                .extracting(InboxItemView::title)
                .containsExactly("Task NEW");
    }

    @Test
    void inboxRestControllerEnforcesActorAndUpdatesReadState() {
        publisher.publish(NotificationRequest.builder("task.assigned")
                .tenantId("alpha")
                .targetRecipient("alice")
                .payload(Map.of("code", "R-1", "assignee", "Alice", "summary", "Check REST"))
                .channelsOverride(List.of("in-app"))
                .build());
        deliveryService.processPendingDeliveries();

        // Unauthenticated actor gets 401.
        assertThat(inboxRestController.unreadCount().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        hostSpi.setActor(new NotificationActor("alice", "alpha"));
        ResponseEntity<Map<String, Long>> unread = inboxRestController.unreadCount();
        assertThat(unread.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(unread.getBody()).containsEntry("unreadCount", 1L);

        List<InboxItemView> items = inboxRestController.list(true, 20).getBody();
        assertThat(items).hasSize(1);

        ResponseEntity<InboxItemView> marked = inboxRestController.markRead(items.getFirst().id());
        assertThat(marked.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(marked.getBody().isUnread()).isFalse();
        assertThat(inboxRestController.unreadCount().getBody()).containsEntry("unreadCount", 0L);
    }
}
