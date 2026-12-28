// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.template;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FreeMarkerTemplateRendererTest {

    private final FreeMarkerTemplateRenderer renderer = new FreeMarkerTemplateRenderer();

    @Test
    void rendersPlaceholdersAndConditionals() {
        NotificationTemplate template = NotificationTemplate.of(
                "task.assigned",
                "max",
                "Task ${taskId}",
                "Hello ${user}, <#if urgent>URGENT: </#if>please review ${item}.");

        FreeMarkerTemplateRenderer.RenderedContent rendered = renderer.render(
                template,
                Map.of("taskId", 42, "user", "Alice", "urgent", true, "item", "Draft #7"),
                Locale.ENGLISH);

        assertThat(rendered.title()).isEqualTo("Task 42");
        assertThat(rendered.body()).isEqualTo("Hello Alice, URGENT: please review Draft #7.");
    }

    @Test
    void failsFastWhenRequiredPlaceholderIsMissing() {
        NotificationTemplate template = NotificationTemplate.of(
                "task.assigned",
                "max",
                "Task",
                "Please review ${missingField}.");

        assertThatThrownBy(() -> renderer.render(template, Map.of("other", "value"), Locale.ENGLISH))
                .isInstanceOf(NotificationTemplateException.class)
                .hasMessageContaining("missingField");
    }

    @Test
    void resolvesTemplatesWithChannelAndLocaleFallback() {
        InMemoryNotificationTemplateResolver resolver = new InMemoryNotificationTemplateResolver(List.of(
                NotificationTemplate.of("order.ready", "*", "Generic", "Generic body"),
                NotificationTemplate.of("order.ready", "max", Locale.forLanguageTag("ru"), "Заказ", "Готов"),
                NotificationTemplate.of("order.ready", "max", Locale.forLanguageTag("ru-RU"), "Заказ RU", "Готов RU")));

        assertThat(resolver.resolve("order.ready", "max", Locale.forLanguageTag("ru-RU")))
                .get()
                .extracting(NotificationTemplate::titleTemplate)
                .isEqualTo("Заказ RU");

        assertThat(resolver.resolve("order.ready", "max", Locale.forLanguageTag("ru-KZ")))
                .get()
                .extracting(NotificationTemplate::titleTemplate)
                .isEqualTo("Заказ");

        assertThat(resolver.resolve("order.ready", "telegram", Locale.ENGLISH))
                .get()
                .extracting(NotificationTemplate::titleTemplate)
                .isEqualTo("Generic");
    }
}
