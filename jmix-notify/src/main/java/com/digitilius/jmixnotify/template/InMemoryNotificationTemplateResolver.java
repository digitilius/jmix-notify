// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.template;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Default in-memory {@link NotificationTemplateResolver} with fallback order:
 * <ol>
 *   <li>(eventType, channelId, exact locale tag)</li>
 *   <li>(eventType, channelId, language-only locale)</li>
 *   <li>(eventType, channelId, default/null locale)</li>
 *   <li>(eventType, "*", exact locale tag)</li>
 *   <li>(eventType, "*", language-only locale)</li>
 *   <li>(eventType, "*", default/null locale)</li>
 * </ol>
 */
public class InMemoryNotificationTemplateResolver implements NotificationTemplateResolver {

    private final Map<TemplateKey, NotificationTemplate> templates = new ConcurrentHashMap<>();

    public InMemoryNotificationTemplateResolver(List<NotificationTemplate> beanTemplates) {
        if (beanTemplates != null) {
            for (NotificationTemplate template : beanTemplates) {
                register(template);
            }
        }
    }

    public void register(NotificationTemplate template) {
        String localeKey = normalizeLocale(template.locale());
        templates.put(new TemplateKey(template.eventType(), template.channelId(), localeKey), template);
    }

    public void clear() {
        templates.clear();
    }

    @Override
    public Optional<NotificationTemplate> resolve(String eventType, String channelId, Locale locale) {
        Optional<NotificationTemplate> direct = resolveForChannel(eventType, channelId, locale);
        if (direct.isPresent()) {
            return direct;
        }
        if (!NotificationTemplate.ANY_CHANNEL.equals(channelId)) {
            return resolveForChannel(eventType, NotificationTemplate.ANY_CHANNEL, locale);
        }
        return Optional.empty();
    }

    private Optional<NotificationTemplate> resolveForChannel(String eventType, String channelId, Locale locale) {
        if (locale != null) {
            String fullTag = locale.toLanguageTag().toLowerCase(Locale.ROOT);
            NotificationTemplate exact = templates.get(new TemplateKey(eventType, channelId, fullTag));
            if (exact != null) {
                return Optional.of(exact);
            }
            String lang = locale.getLanguage().toLowerCase(Locale.ROOT);
            if (!lang.isEmpty() && !lang.equals(fullTag)) {
                NotificationTemplate byLang = templates.get(new TemplateKey(eventType, channelId, lang));
                if (byLang != null) {
                    return Optional.of(byLang);
                }
            }
        }
        return Optional.ofNullable(templates.get(new TemplateKey(eventType, channelId, "")));
    }

    private static String normalizeLocale(Locale locale) {
        return locale == null ? "" : locale.toLanguageTag().toLowerCase(Locale.ROOT);
    }

    private record TemplateKey(String eventType, String channelId, String localeTag) {
    }
}
