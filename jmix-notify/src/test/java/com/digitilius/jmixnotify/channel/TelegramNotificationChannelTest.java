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

class TelegramNotificationChannelTest {

    private HttpServer server;
    private final AtomicInteger responseStatus = new AtomicInteger(200);
    private final AtomicReference<String> responseBody = new AtomicReference<>("{\"ok\":true,\"result\":{\"message_id\":551}}");
    private final AtomicReference<String> lastPath = new AtomicReference<>();
    private final AtomicReference<String> lastRequestBody = new AtomicReference<>();

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            lastPath.set(exchange.getRequestURI().getPath());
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

    private TelegramNotificationChannel channel() {
        JmixNotifyProperties props = new JmixNotifyProperties();
        props.getTelegram().setEnabled(true);
        props.getTelegram().setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        props.getTelegram().setBotToken("12345:ABC");
        props.getTelegram().setParseMode("HTML");
        return new TelegramNotificationChannel(props, new ObjectMapper());
    }

    private RenderedNotification sample() {
        return new RenderedNotification(
                UUID.randomUUID(), "alpha", "alice", "task.assigned", "telegram",
                "Alert", "Body text", "https://app.example.com/1", "key-2");
    }

    @Test
    void sendsMessageToTelegramBotApiAndExtractsMessageId() {
        ChannelDeliveryResult result = channel().send(sample(), "100200300");

        assertThat(result).isEqualTo(new ChannelDeliveryResult.Sent("551"));
        assertThat(lastPath.get()).isEqualTo("/bot12345:ABC/sendMessage");
        assertThat(lastRequestBody.get())
                .contains("\"chat_id\":\"100200300\"")
                .contains("\"parse_mode\":\"HTML\"")
                .contains("Alert")
                .contains("Body text");
    }

    @Test
    void classifies403AsPermanentFailureAnd429AsRetryable() {
        responseStatus.set(403);
        responseBody.set("{\"ok\":false,\"description\":\"Forbidden: bot was blocked by the user\"}");
        assertThat(channel().send(sample(), "100200300")).isInstanceOf(ChannelDeliveryResult.PermanentFailure.class);

        responseStatus.set(429);
        responseBody.set("{\"ok\":false,\"description\":\"Too Many Requests\"}");
        assertThat(channel().send(sample(), "100200300")).isInstanceOf(ChannelDeliveryResult.RetryableFailure.class);
    }
}
