// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.testapp;

import static org.assertj.core.api.Assertions.assertThat;

import com.digitilius.jmixnotify.JmixNotifyConfiguration;
import io.jmix.core.JmixModules;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

@SpringBootTest
class StarterContextTest {

    @Autowired
    ApplicationContext context;

    @Autowired
    JmixModules modules;

    @Test
    void starterRegistersJmixModule() {
        assertThat(context.getBeansOfType(JmixNotifyConfiguration.class)).hasSize(1);
        assertThat(modules.get(JmixNotifyConfiguration.class.getPackageName())).isNotNull();
    }
}
