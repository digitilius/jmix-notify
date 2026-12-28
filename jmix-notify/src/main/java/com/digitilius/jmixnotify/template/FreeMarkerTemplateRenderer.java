// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.template;

import freemarker.template.Configuration;
import freemarker.template.Template;
import freemarker.template.TemplateException;
import freemarker.template.TemplateExceptionHandler;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Renders notification titles and bodies using Apache FreeMarker.
 * <p>
 * Missing required parameters fail fast with {@link NotificationTemplateException}
 * so incomplete messages are never sent blindly to external channels.
 */
@Component
public class FreeMarkerTemplateRenderer {

    private final Configuration configuration;

    public FreeMarkerTemplateRenderer() {
        this.configuration = new Configuration(Configuration.VERSION_2_3_34);
        this.configuration.setDefaultEncoding(StandardCharsets.UTF_8.name());
        this.configuration.setTemplateExceptionHandler(TemplateExceptionHandler.RETHROW_HANDLER);
        this.configuration.setLogTemplateExceptions(false);
        this.configuration.setWrapUncheckedExceptions(true);
        this.configuration.setFallbackOnNullLoopVariable(false);
    }

    public RenderedContent render(NotificationTemplate template, Map<String, Object> model, Locale locale) {
        String renderedTitle = template.titleTemplate() == null || template.titleTemplate().isEmpty()
                ? null
                : renderString(template.eventType() + ":title", template.titleTemplate(), model, locale);
        String renderedBody = renderString(template.eventType() + ":body", template.bodyTemplate(), model, locale);
        return new RenderedContent(renderedTitle, renderedBody);
    }

    public String renderString(String name, String source, Map<String, Object> model, Locale locale) {
        try {
            Template ftl = new Template(name, new StringReader(source), configuration);
            if (locale != null) {
                ftl.setLocale(locale);
            }
            StringWriter out = new StringWriter();
            ftl.process(model == null ? Map.of() : model, out);
            return out.toString();
        } catch (IOException | TemplateException ex) {
            throw new NotificationTemplateException(
                    "Failed to render notification template '" + name + "': " + ex.getMessage(), ex);
        }
    }

    public record RenderedContent(String title, String body) {
    }
}
