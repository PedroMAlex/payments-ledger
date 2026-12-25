package io.github.pedromalex.ledger.support;

import java.security.SecureRandom;
import java.util.HexFormat;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Base for integration tests: the whole application over HTTP against a real PostgreSQL, with the
 * schema applied by Flyway exactly as in production.
 *
 * <p>The container starts once per test run (the static initializer) and is shared by every
 * subclass; Testcontainers removes it when the JVM exits. Sharing one container also lets Spring
 * reuse one application context across test classes, because the properties never change.
 *
 * <p>Flyway connects as the container's superuser, standing in for the bootstrap login. The
 * application connects as {@code ledger_app}, whose password is generated here at runtime so that
 * no credential is ever committed.
 */
// The simulated rail's route is on here, as in a demonstration; SimulatorDisabledIT proves the default.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "ledger.rail.simulator.enabled=true")
public abstract class IntegrationTest {

    protected static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    protected static final String APP_ROLE = "ledger_app";
    protected static final String APP_PASSWORD = randomPassword();
    // Generated per run, like the database password, so no bootstrap token is ever committed.
    protected static final String BOOTSTRAP_TOKEN = randomPassword();

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.password", () -> APP_PASSWORD);
        registry.add("spring.flyway.url", POSTGRES::getJdbcUrl);
        registry.add("spring.flyway.user", POSTGRES::getUsername);
        registry.add("spring.flyway.password", POSTGRES::getPassword);
        registry.add("spring.flyway.placeholders.app_password", () -> APP_PASSWORD);
        registry.add("ledger.bootstrap.token", () -> BOOTSTRAP_TOKEN);
    }

    // Hex keeps the password free of quotes, since V1 embeds it in a SQL string literal.
    private static String randomPassword() {
        byte[] bytes = new byte[24];
        new SecureRandom().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}
