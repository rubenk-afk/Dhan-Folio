package com.pennypilot;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.ActiveProfiles;

/** No DB_URL/DB_PASSWORD fallback: the production database cannot be selected by accident. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public abstract class MySqlIntegrationTest {
    @DynamicPropertySource
    static void isolatedDatabase(DynamicPropertyRegistry r) {
        String url = System.getenv("TEST_DB_URL");
        if (url == null || !url.matches("jdbc:mysql://(127\\.0\\.0\\.1|localhost):[0-9]+/pennypilot_test")) {
            throw new IllegalStateException("Tests require an explicit loopback TEST_DB_URL ending exactly in /pennypilot_test");
        }
        String password = System.getenv("TEST_DB_PASSWORD");
        if (password == null || password.isBlank()) throw new IllegalStateException("TEST_DB_PASSWORD required");
        r.add("spring.datasource.url", () -> url);
        r.add("spring.datasource.username", () -> System.getenv().getOrDefault("TEST_DB_USERNAME", "pennypilot_test"));
        r.add("spring.datasource.password", () -> password);
        r.add("app.jwt.secret", () -> "dGVzdC1vbmx5LW5vdC1hLWRlcGxveW1lbnQtc2VjcmV0LTAwMDE=");
        r.add("app.totp.key", () -> "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=");
        r.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        r.add("spring.flyway.enabled", () -> "true");
        r.add("spring.flyway.baseline-on-migrate", () -> "false");
        r.add("spring.flyway.clean-disabled", () -> "true");
        r.add("spring.jpa.open-in-view", () -> "false");
    }
}
