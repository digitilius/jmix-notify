// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify;

import com.digitilius.jmixnotify.spi.DefaultNotificationHostSpi;
import com.digitilius.jmixnotify.spi.DefaultNotificationRecipientResolver;
import com.digitilius.jmixnotify.spi.NotificationHostSpi;
import com.digitilius.jmixnotify.spi.NotificationRecipientResolver;
import com.digitilius.jmixnotify.template.InMemoryNotificationTemplateResolver;
import com.digitilius.jmixnotify.template.NotificationTemplate;
import com.digitilius.jmixnotify.template.NotificationTemplateResolver;
import io.jmix.core.CoreConfiguration;
import io.jmix.core.annotation.JmixModule;
import io.jmix.data.DataConfiguration;
import io.jmix.eclipselink.EclipselinkConfiguration;
import java.time.Clock;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Jmix module configuration of the jmix-notify add-on.
 * <p>
 * The host includes the add-on Liquibase changelog
 * {@code /com/digitilius/jmixnotify/liquibase/changelog.xml} in its master changelog.
 */
@Configuration
@ComponentScan
@ConfigurationPropertiesScan
@EnableScheduling
@JmixModule(dependsOn = {CoreConfiguration.class, DataConfiguration.class, EclipselinkConfiguration.class})
public class JmixNotifyConfiguration {

    @Bean
    @ConditionalOnMissingBean(Clock.class)
    public Clock notifyClock() {
        return Clock.systemUTC();
    }

    @Bean
    @ConditionalOnMissingBean(NotificationHostSpi.class)
    public NotificationHostSpi defaultNotificationHostSpi() {
        return new DefaultNotificationHostSpi();
    }

    @Bean
    @ConditionalOnMissingBean(NotificationRecipientResolver.class)
    public NotificationRecipientResolver defaultNotificationRecipientResolver() {
        return new DefaultNotificationRecipientResolver();
    }

    @Bean
    @ConditionalOnMissingBean(NotificationTemplateResolver.class)
    public InMemoryNotificationTemplateResolver defaultNotificationTemplateResolver(
            List<NotificationTemplate> beanTemplates) {
        return new InMemoryNotificationTemplateResolver(beanTemplates);
    }
}
