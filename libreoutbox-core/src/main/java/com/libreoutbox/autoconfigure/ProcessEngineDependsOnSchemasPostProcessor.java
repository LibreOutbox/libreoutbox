// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.autoconfigure;

import org.flowable.engine.ProcessEngine;
import org.flowable.spring.ProcessEngineFactoryBean;
import org.springframework.boot.autoconfigure.AbstractDependsOnBeanFactoryPostProcessor;

/**
 * Starts the sequence engine only after the {@code flowable} schema exists: the engine creates its
 * tables in that schema while it starts.
 */
class ProcessEngineDependsOnSchemasPostProcessor extends AbstractDependsOnBeanFactoryPostProcessor {
    ProcessEngineDependsOnSchemasPostProcessor() {
        super(
                ProcessEngine.class,
                ProcessEngineFactoryBean.class,
                DatabaseConfiguration.SCHEMAS_BEAN_NAME);
    }
}
