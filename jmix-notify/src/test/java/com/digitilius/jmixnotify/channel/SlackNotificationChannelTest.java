// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.channel;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitilius.jmixnotify.JmixNotifyProperties;
import com.digitilius.jmixnotify.RenderedNotification;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class SlackNotificationChannelTest {

    private HttpServer server;
    private final AtomicInteger responseStatus = new AtomicInteger(200);
    private final AtomicReference<String> responseBody = new AtomicReference<>("{\"ok\":true,\"ts\":\"1710000000.000100\"}");
    private final AtomicReference<String> lastPath = new AtomicReference<>();
    private final AtomicReference<String> lastAuthorization = new AtomicReference<>();
    private final AtomicReference<String> lastRequestBody = new AtomicReference<>();
    private final AtomicInteger hits = new AtomicInteger();

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            hits.incrementAndGet();
            lastPath.set(exchange.getRequestURI().getPath());
            lastAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            lastRequestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = responseBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(responseStatus.get(), bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    private String base() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private JmixNotifyProperties props() {
        JmixNotifyProperties props = new JmixNotifyProperties();
        props.getSlack().setEnabled(true);
        props.getSlack().setApiBaseUrl(base() + "/api");
        return props;
    }

    private SlackNotificationChannel channel(JmixNotifyProperties props) {
        return new SlackNotificationChannel(props, new ObjectMapper());
    }

    private RenderedNotification sample() {
        return new RenderedNotification(
                UUID.randomUUID(), "alpha", "alice", "task.assigned", "slack",
                "Alert", "Body text", "https://app.example.com/1", "key-3");
    }

    @Test
    void botApiPostsChatMessageWithBearerTokenAndExtractsTimestamp() {
        JmixNotifyProperties props = props();
        props.getSlack().setBotToken("xoxb-test-token");

        ChannelDeliveryResult result = channel(props).send(sample(), "C0123456789");

        assertThat(result).isEqualTo(new ChannelDeliveryResult.Sent("1710000000.000100"));
        assertThat(lastPath.get()).isEqualTo("/api/chat.postMessage");
        assertThat(lastAuthorization.get()).isEqualTo("Bearer xoxb-test-token");
        assertThat(lastRequestBody.get())
                .contains("\"channel\":\"C0123456789\"")
                .contains("Alert")
                .contains("Body text")
                .contains("https://app.example.com/1");
    }

    @Test
    void botApiAcceptsUserAndDirectMessageIds() {
        JmixNotifyProperties props = props();
        props.getSlack().setBotToken("xoxb-test-token");
        SlackNotificationChannel channel = channel(props);

        assertThat(channel.send(sample(), "U0123456789")).isInstanceOf(ChannelDeliveryResult.Sent.class);
        assertThat(lastRequestBody.get()).contains("\"channel\":\"U0123456789\"");

        assertThat(channel.send(sample(), "D0123456789")).isInstanceOf(ChannelDeliveryResult.Sent.class);
        assertThat(lastRequestBody.get()).contains("\"channel\":\"D0123456789\"");
    }

    @Test
    void botApiOkFalseRetryableErrorsAreRetryable() {
        JmixNotifyProperties props = props();
        props.getSlack().setBotToken("xoxb-test-token");
        SlackNotificationChannel channel = channel(props);

        for (String error : new String[] {"ratelimited", "service_unavailable", "internal_error"}) {
            responseStatus.set(200);
            responseBody.set("{\"ok\":false,\"error\":\"" + error + "\"}");
            assertThat(channel.send(sample(), "C0123456789"))
                    .as(error)
                    .isInstanceOf(ChannelDeliveryResult.RetryableFailure.class);
        }
    }

    @Test
    void botApiOkFalsePermanentErrorsArePermanent() {
        JmixNotifyProperties props = props();
        props.getSlack().setBotToken("xoxb-test-token");
        SlackNotificationChannel channel = channel(props);

        for (String error : new String[] {
                "channel_not_found", "invalid_auth", "not_in_channel", "is_archived", "account_inactive"}) {
            responseStatus.set(200);
            responseBody.set("{\"ok\":false,\"error\":\"" + error + "\"}");
            ChannelDeliveryResult result = channel.send(sample(), "C0123456789");
            assertThat(result).as(error).isInstanceOf(ChannelDeliveryResult.PermanentFailure.class);
            assertThat(((ChannelDeliveryResult.PermanentFailure) result).errorMessage()).contains(error);
        }
    }

    @Test
    void botApiHttp429And5xxAreRetryableAndOther4xxArePermanent() {
        JmixNotifyProperties props = props();
        props.getSlack().setBotToken("xoxb-test-token");
        SlackNotificationChannel channel = channel(props);

        responseStatus.set(429);
        responseBody.set("rate limited");
        assertThat(channel.send(sample(), "C0123456789")).isInstanceOf(ChannelDeliveryResult.RetryableFailure.class);

        responseStatus.set(500);
        responseBody.set("oops");
        assertThat(channel.send(sample(), "C0123456789")).isInstanceOf(ChannelDeliveryResult.RetryableFailure.class);

        responseStatus.set(503);
        assertThat(channel.send(sample(), "C0123456789")).isInstanceOf(ChannelDeliveryResult.RetryableFailure.class);

        responseStatus.set(401);
        responseBody.set("unauthorized");
        assertThat(channel.send(sample(), "C0123456789")).isInstanceOf(ChannelDeliveryResult.PermanentFailure.class);
    }

    @Test
    void incomingWebhookUsesPerUserUrlAndTreats2xxAsSuccess() {
        JmixNotifyProperties props = props();
        props.getSlack().setBotToken("xoxb-test-token");
        responseBody.set("ok");

        ChannelDeliveryResult result = channel(props).send(sample(), base() + "/hooks/user");

        assertThat(result).isInstanceOf(ChannelDeliveryResult.Sent.class);
        assertThat(lastPath.get()).isEqualTo("/hooks/user");
        assertThat(lastAuthorization.get()).isNull();
        assertThat(lastRequestBody.get())
                .contains("\"text\":")
                .contains("Alert")
                .contains("Body text")
                .doesNotContain("\"channel\"");
    }

    @Test
    void incomingWebhookClassifies4xxAsPermanentAnd429And5xxAsRetryable() {
        JmixNotifyProperties props = props();
        SlackNotificationChannel channel = channel(props);
        String url = base() + "/hooks/team";

        responseStatus.set(400);
        responseBody.set("invalid_payload");
        assertThat(channel.send(sample(), url)).isInstanceOf(ChannelDeliveryResult.PermanentFailure.class);

        responseStatus.set(404);
        responseBody.set("no_service");
        assertThat(channel.send(sample(), url)).isInstanceOf(ChannelDeliveryResult.PermanentFailure.class);

        responseStatus.set(429);
        assertThat(channel.send(sample(), url)).isInstanceOf(ChannelDeliveryResult.RetryableFailure.class);

        responseStatus.set(500);
        assertThat(channel.send(sample(), url)).isInstanceOf(ChannelDeliveryResult.RetryableFailure.class);
    }

    @Test
    void fallsBackToDefaultChannelWhenRecipientAddressIsMissing() {
        JmixNotifyProperties props = props();
        props.getSlack().setBotToken("xoxb-test-token");
        props.getSlack().setDefaultChannel("CDEFAULT01");
        SlackNotificationChannel channel = channel(props);

        assertThat(channel.allowsMissingRecipientAddress()).isTrue();
        assertThat(channel.send(sample(), null)).isInstanceOf(ChannelDeliveryResult.Sent.class);
        assertThat(lastPath.get()).isEqualTo("/api/chat.postMessage");
        assertThat(lastRequestBody.get()).contains("\"channel\":\"CDEFAULT01\"");

        assertThat(channel.send(sample(), "  ")).isInstanceOf(ChannelDeliveryResult.Sent.class);
        assertThat(lastRequestBody.get()).contains("\"channel\":\"CDEFAULT01\"");
    }

    @Test
    void perUserAddressWinsOverDefaultChannel() {
        JmixNotifyProperties props = props();
        props.getSlack().setBotToken("xoxb-test-token");
        props.getSlack().setDefaultChannel("CDEFAULT01");

        assertThat(channel(props).send(sample(), "CUSER0001")).isInstanceOf(ChannelDeliveryResult.Sent.class);
        assertThat(lastRequestBody.get()).contains("\"channel\":\"CUSER0001\"").doesNotContain("CDEFAULT01");
    }

    @Test
    void fallsBackToConfiguredWebhookWhenNoBotTokenIsUsed() {
        JmixNotifyProperties props = props();
        props.getSlack().setWebhookUrl(base() + "/hooks/fallback");
        responseBody.set("ok");
        SlackNotificationChannel channel = channel(props);

        assertThat(channel.allowsMissingRecipientAddress()).isTrue();
        assertThat(channel.send(sample(), null)).isInstanceOf(ChannelDeliveryResult.Sent.class);
        assertThat(lastPath.get()).isEqualTo("/hooks/fallback");
        assertThat(lastAuthorization.get()).isNull();

        // A stored Slack user id cannot be used without a bot token, so the webhook fallback is used.
        assertThat(channel.send(sample(), "U0123456789")).isInstanceOf(ChannelDeliveryResult.Sent.class);
        assertThat(lastPath.get()).isEqualTo("/hooks/fallback");
    }

    @Test
    void blankAddressWithoutFallbackIsPermanentAndDoesNotCallSlack() {
        JmixNotifyProperties props = props();
        props.getSlack().setBotToken("xoxb-test-token");
        SlackNotificationChannel channel = channel(props);

        assertThat(channel.allowsMissingRecipientAddress()).isFalse();
        assertThat(channel.send(sample(), null)).isInstanceOf(ChannelDeliveryResult.PermanentFailure.class);
        assertThat(hits.get()).isZero();
    }

    @Test
    void misconfiguredChannelIdWithoutTokenOrWebhookIsPermanent() {
        JmixNotifyProperties props = props();
        SlackNotificationChannel channel = channel(props);

        assertThat(channel.send(sample(), "C0123456789")).isInstanceOf(ChannelDeliveryResult.PermanentFailure.class);
        assertThat(channel.send(sample(), null)).isInstanceOf(ChannelDeliveryResult.PermanentFailure.class);
        assertThat(hits.get()).isZero();
    }

    @Test
    void networkFailureIsRetryable() {
        JmixNotifyProperties props = props();
        props.getSlack().setBotToken("xoxb-test-token");
        SlackNotificationChannel channel = channel(props);
        server.stop(0);

        assertThat(channel.send(sample(), "C0123456789")).isInstanceOf(ChannelDeliveryResult.RetryableFailure.class);
    }
}
