// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.support;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Base class of integration tests: full application context, MockMvc and a clean database. */
@SpringBootTest(classes = IntegrationTestApplication.class)
@AutoConfigureMockMvc
@ActiveProfiles("it")
@Import({DatabaseCleaner.class, Api.class, People.class, OAuthClientFlow.class})
public abstract class IntegrationTest {
    @Autowired protected MockMvc mvc;
    @Autowired protected Api api;
    @Autowired protected People people;
    @Autowired protected OAuthClientFlow oauth;
    @Autowired private DatabaseCleaner cleaner;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
        registry.add("libreoutbox.providers.brevo.base-url", BrevoStub::baseUrl);
        registry.add("libreoutbox.providers.resend.base-url", ResendStub::baseUrl);
        // Referenced by application-it.yml, so a test class can still set libreoutbox.renderer.url.
        registry.add("libreoutbox.test.renderer-url", TestRenderer::url);
    }

    @BeforeEach
    void cleanDatabase() {
        cleaner.clean();
    }
}
