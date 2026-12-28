// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.template;

/**
 * Thrown when a notification template is missing or fails to render (e.g. missing required parameter).
 */
public class NotificationTemplateException extends RuntimeException {

    public NotificationTemplateException(String message) {
        super(message);
    }

    public NotificationTemplateException(String message, Throwable cause) {
        super(message, cause);
    }
}
