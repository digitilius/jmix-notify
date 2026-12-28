// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.channel;

import com.digitilius.jmixnotify.JmixNotifyProperties;
import com.digitilius.jmixnotify.RenderedNotification;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.mail.MailParseException;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Built-in {@code email} channel backed by Spring's {@link JavaMailSender}.
 * Only registered when {@code spring-boot-starter-mail} is on the classpath,
 * a {@link JavaMailSender} bean exists, and {@code jmix.notify.email.enabled=true}.
 */
@Component
@ConditionalOnClass(JavaMailSender.class)
@ConditionalOnBean(JavaMailSender.class)
@ConditionalOnProperty(prefix = "jmix.notify.email", name = "enabled", havingValue = "true")
public class EmailNotificationChannel implements NotificationChannel {

    public static final String CHANNEL_ID = "email";

    private final JavaMailSender mailSender;
    private final JmixNotifyProperties properties;

    public EmailNotificationChannel(JavaMailSender mailSender, JmixNotifyProperties properties) {
        this.mailSender = mailSender;
        this.properties = properties;
    }

    @Override
    public String getChannelId() {
        return CHANNEL_ID;
    }

    @Override
    public ChannelDeliveryResult send(RenderedNotification notification, String recipientAddress) {
        JmixNotifyProperties.Email email = properties.getEmail();
        SimpleMailMessage message = new SimpleMailMessage();
        if (email.getFrom() != null && !email.getFrom().isBlank()) {
            message.setFrom(email.getFrom());
        }
        message.setTo(recipientAddress);
        String subject = (notification.title() != null && !notification.title().isBlank())
                ? notification.title()
                : email.getDefaultSubject();
        message.setSubject(subject);

        StringBuilder text = new StringBuilder(notification.body());
        if (notification.actionUrl() != null && !notification.actionUrl().isBlank()) {
            text.append("\n\n").append(notification.actionUrl());
        }
        message.setText(text.toString());

        try {
            mailSender.send(message);
            return ChannelDeliveryResult.sent(notification.deliveryId().toString());
        } catch (MailParseException | MailPreparationException | MailAuthenticationException ex) {
            return ChannelDeliveryResult.permanentFailure("Email permanent error: " + ex.getMessage());
        } catch (MailException ex) {
            return ChannelDeliveryResult.retryableFailure("Email transient error: " + ex.getMessage());
        }
    }
}
