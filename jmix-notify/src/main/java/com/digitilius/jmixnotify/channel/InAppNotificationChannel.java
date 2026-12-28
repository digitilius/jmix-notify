// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.channel;

import com.digitilius.jmixnotify.RenderedNotification;
import com.digitilius.jmixnotify.inbox.InboxItemView;
import com.digitilius.jmixnotify.inbox.InboxService;
import org.springframework.stereotype.Component;

/**
 * Built-in {@code in-app} channel that writes notifications into the recipient's persistent inbox.
 */
@Component
public class InAppNotificationChannel implements NotificationChannel {

    public static final String CHANNEL_ID = "in-app";

    private final InboxService inboxService;

    public InAppNotificationChannel(InboxService inboxService) {
        this.inboxService = inboxService;
    }

    @Override
    public String getChannelId() {
        return CHANNEL_ID;
    }

    @Override
    public boolean isExternal() {
        return false;
    }

    @Override
    public ChannelDeliveryResult send(RenderedNotification notification, String recipientAddress) {
        InboxItemView item = inboxService.createItem(notification);
        return ChannelDeliveryResult.sent(item.id().toString());
    }
}
