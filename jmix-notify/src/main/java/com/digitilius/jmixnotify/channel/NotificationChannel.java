// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.channel;

import com.digitilius.jmixnotify.RenderedNotification;

/**
 * Pluggable delivery channel SPI.
 * Hosts may register any Spring bean implementing this interface to add custom delivery channels.
 */
public interface NotificationChannel {

    /**
     * Unique channel identifier (for example {@code in-app}, {@code max}, {@code telegram}, {@code email}).
     */
    String getChannelId();

    /**
     * Whether this channel sends notifications outside the application (and therefore requires a recipient address
     * and respects quiet hours).
     */
    default boolean isExternal() {
        return true;
    }

    /**
     * Whether an external delivery may be attempted when the recipient has no channel address,
     * for example because the channel has a configured fallback destination.
     */
    default boolean allowsMissingRecipientAddress() {
        return false;
    }

    /**
     * Sends a rendered notification to the resolved recipient address.
     *
     * @param notification rendered message
     * @param recipientAddress channel-specific address (may be {@code null} for non-external channels like {@code in-app})
     * @return classified outcome determining whether to mark sent, schedule retry, or fail permanently
     */
    ChannelDeliveryResult send(RenderedNotification notification, String recipientAddress);
}
