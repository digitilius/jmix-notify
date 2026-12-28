// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.channel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.digitilius.jmixnotify.JmixNotifyProperties;
import com.digitilius.jmixnotify.RenderedNotification;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

class EmailNotificationChannelTest {

    private RenderedNotification sample() {
        return new RenderedNotification(
                UUID.randomUUID(), "alpha", "alice", "task.assigned", "email",
                "Task Assigned", "Please review the document.", "https://app.example.com/doc/1", "key-3");
    }

    @Test
    void sendsSimpleMailMessageWithExpectedFields() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        JmixNotifyProperties props = new JmixNotifyProperties();
        props.getEmail().setEnabled(true);
        props.getEmail().setFrom("noreply@example.com");

        EmailNotificationChannel channel = new EmailNotificationChannel(mailSender, props);
        ChannelDeliveryResult result = channel.send(sample(), "alice@example.com");

        assertThat(result).isInstanceOf(ChannelDeliveryResult.Sent.class);
        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());
        SimpleMailMessage msg = captor.getValue();
        assertThat(msg.getFrom()).isEqualTo("noreply@example.com");
        assertThat(msg.getTo()).containsExactly("alice@example.com");
        assertThat(msg.getSubject()).isEqualTo("Task Assigned");
        assertThat(msg.getText()).contains("Please review the document.").contains("https://app.example.com/doc/1");
    }

    @Test
    void classifiesMailExceptionsCorrectly() {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        JmixNotifyProperties props = new JmixNotifyProperties();
        EmailNotificationChannel channel = new EmailNotificationChannel(mailSender, props);

        doThrow(new MailSendException("SMTP timeout")).when(mailSender).send(any(SimpleMailMessage.class));
        assertThat(channel.send(sample(), "alice@example.com"))
                .isInstanceOf(ChannelDeliveryResult.RetryableFailure.class);

        doThrow(new MailAuthenticationException("Bad credentials")).when(mailSender).send(any(SimpleMailMessage.class));
        assertThat(channel.send(sample(), "alice@example.com"))
                .isInstanceOf(ChannelDeliveryResult.PermanentFailure.class);
    }
}
