// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.autoconfigure;

import com.digitilius.jmixnotify.JmixNotifyConfiguration;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Import;

/**
 * Spring Boot auto-configuration that plugs the jmix-notify module into a Jmix application.
 */
@AutoConfiguration
@Import(JmixNotifyConfiguration.class)
public class JmixNotifyAutoConfiguration {
}
