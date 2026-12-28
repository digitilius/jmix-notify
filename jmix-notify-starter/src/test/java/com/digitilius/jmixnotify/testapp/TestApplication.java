// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.testapp;

import com.digitilius.jmixnotify.RenderedNotification;
import com.digitilius.jmixnotify.channel.ChannelDeliveryResult;
import com.digitilius.jmixnotify.channel.NotificationChannel;
import com.digitilius.jmixnotify.inbox.InboxItemView;
import com.digitilius.jmixnotify.spi.InAppNotificationListener;
import com.digitilius.jmixnotify.spi.NotificationActor;
import com.digitilius.jmixnotify.spi.NotificationHostSpi;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@SpringBootApplication
public class TestApplication {

    @Bean
    @Primary
    @ConfigurationProperties("main.datasource")
    DataSourceProperties dataSourceProperties() {
        return new DataSourceProperties();
    }

    @Bean
    @Primary
    @ConfigurationProperties("main.datasource.hikari")
    DataSource dataSource(DataSourceProperties dataSourceProperties) {
        return dataSourceProperties.initializeDataSourceBuilder().build();
    }

    @Bean
    @Primary
    MutableClock mutableClock() {
        return new MutableClock(Instant.parse("2026-12-28T12:00:00Z"));
    }

    @Bean
    TestHostSpi testHostSpi() {
        return new TestHostSpi();
    }

    @Bean
    RecordingInAppListener recordingInAppListener() {
        return new RecordingInAppListener();
    }

    @Bean
    StubExternalChannel stubExternalChannel() {
        return new StubExternalChannel();
    }

    public static class TestHostSpi implements NotificationHostSpi {
        private final AtomicReference<NotificationActor> actor = new AtomicReference<>();

        public void setActor(NotificationActor current) {
            actor.set(current);
        }

        @Override
        public Optional<NotificationActor> currentActor() {
            return Optional.ofNullable(actor.get());
        }

        @Override
        public Optional<String> baseActionUrl(String tenantId) {
            return Optional.of("https://app.example.com/" + (tenantId == null ? "default" : tenantId));
        }
    }

    public static class RecordingInAppListener implements InAppNotificationListener {
        private final List<InboxItemView> received = new CopyOnWriteArrayList<>();

        @Override
        public void onInboxItemCreated(InboxItemView item) {
            received.add(item);
        }

        public List<InboxItemView> getReceived() {
            return List.copyOf(received);
        }

        public void clear() {
            received.clear();
        }
    }

    public static class StubExternalChannel implements NotificationChannel {
        private final List<SentRecord> sent = new CopyOnWriteArrayList<>();
        private final List<ChannelDeliveryResult> plannedResults = new ArrayList<>();

        @Override
        public String getChannelId() {
            return "stub-ext";
        }

        public synchronized void planResult(ChannelDeliveryResult result) {
            plannedResults.add(result);
        }

        public synchronized void reset() {
            sent.clear();
            plannedResults.clear();
        }

        public List<SentRecord> getSent() {
            return List.copyOf(sent);
        }

        @Override
        public synchronized ChannelDeliveryResult send(RenderedNotification notification, String recipientAddress) {
            sent.add(new SentRecord(notification, recipientAddress));
            if (!plannedResults.isEmpty()) {
                return plannedResults.removeFirst();
            }
            return ChannelDeliveryResult.sent("stub-msg-" + sent.size());
        }

        public record SentRecord(RenderedNotification notification, String recipientAddress) {
        }
    }
}
