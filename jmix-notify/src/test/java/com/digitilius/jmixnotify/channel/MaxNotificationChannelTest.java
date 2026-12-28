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

class MaxNotificationChannelTest {

    private HttpServer server;
    private final AtomicInteger responseStatus = new AtomicInteger(200);
    private final AtomicReference<String> responseBody = new AtomicReference<>("{\"message\":{\"body\":{\"mid\":\"max-msg-1\"}}}");
    private final AtomicReference<String> lastAuth = new AtomicReference<>();
    private final AtomicReference<String> lastQuery = new AtomicReference<>();
    private final AtomicReference<String> lastRequestBody = new AtomicReference<>();

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/messages", exchange -> {
            lastAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            lastQuery.set(exchange.getRequestURI().getQuery());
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

    private MaxNotificationChannel channel() {
        JmixNotifyProperties props = new JmixNotifyProperties();
        props.getMax().setEnabled(true);
        props.getMax().setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        props.getMax().setBotToken("test-max-token");
        return new MaxNotificationChannel(props, new ObjectMapper());
    }

    private RenderedNotification sample() {
        return new RenderedNotification(
                UUID.randomUUID(), "alpha", "alice", "task.assigned", "max",
                "New task", "Please review item #10", "https://app.example.com/tasks/10", "key-1");
    }

    @Test
    void sendsFormattedRequestAndExtractsMessageId() {
        ChannelDeliveryResult result = channel().send(sample(), "987654");

        assertThat(result).isEqualTo(new ChannelDeliveryResult.Sent("max-msg-1"));
        assertThat(lastAuth.get()).isEqualTo("test-max-token");
        assertThat(lastQuery.get()).isEqualTo("user_id=987654");
        assertThat(lastRequestBody.get()).contains("New task").contains("Please review item #10").contains("https://app.example.com/tasks/10");
    }

    @Test
    void classifies403AsPermanentFailureAnd503AsRetryable() {
        responseStatus.set(403);
        responseBody.set("{\"message\":\"bot stopped by user\"}");
        assertThat(channel().send(sample(), "987654")).isInstanceOf(ChannelDeliveryResult.PermanentFailure.class);

        responseStatus.set(503);
        responseBody.set("service unavailable");
        assertThat(channel().send(sample(), "987654")).isInstanceOf(ChannelDeliveryResult.RetryableFailure.class);
    }
}
