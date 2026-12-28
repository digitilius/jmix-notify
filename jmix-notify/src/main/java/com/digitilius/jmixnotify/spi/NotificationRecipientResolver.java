// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.spi;

import com.digitilius.jmixnotify.NotificationRequest;
import java.util.List;

/**
 * SPI that resolves the recipients of a {@link NotificationRequest}.
 * The host can override this bean to map roles, groups, or domain objects to concrete recipients.
 */
public interface NotificationRecipientResolver {

    List<NotificationRecipient> resolve(NotificationRequest request);
}
