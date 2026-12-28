// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.channel;

/**
 * Classified outcome of a single delivery attempt on a {@link NotificationChannel}.
 */
public sealed interface ChannelDeliveryResult
        permits ChannelDeliveryResult.Sent,
                ChannelDeliveryResult.RetryableFailure,
                ChannelDeliveryResult.PermanentFailure {

    record Sent(String externalMessageId) implements ChannelDeliveryResult {
    }

    record RetryableFailure(String errorMessage) implements ChannelDeliveryResult {
    }

    record PermanentFailure(String errorMessage) implements ChannelDeliveryResult {
    }

    static ChannelDeliveryResult sent(String externalMessageId) {
        return new Sent(externalMessageId);
    }

    static ChannelDeliveryResult retryableFailure(String errorMessage) {
        return new RetryableFailure(errorMessage);
    }

    static ChannelDeliveryResult permanentFailure(String errorMessage) {
        return new PermanentFailure(errorMessage);
    }
}
