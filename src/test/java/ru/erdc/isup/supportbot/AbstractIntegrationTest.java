package ru.erdc.isup.supportbot;



import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import ru.erdc.isup.supportbot.ai.provider.ScriptedAiProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Transactional
@SpringBootTest(classes = {SupportBotApplication.class, AbstractIntegrationTest.ScriptedAiConfiguration.class})
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

    @TestConfiguration
    static class ScriptedAiConfiguration {
        @Bean
        @Primary
        ScriptedAiProvider scriptedAiProvider() {
            return new ScriptedAiProvider();
        }
    }

    protected static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:0.8.0-pg16")
                    .asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("support_bot")
            .withUsername("test")
            .withPassword("test");
    private static final AtomicInteger EXTERNAL_REQUEST_COUNT = new AtomicInteger();
    private static final HttpServer EXTERNAL_HTTP_SERVER = createExternalHttpServer();

    static {
        POSTGRES.start();
    }

    @BeforeAll
    static void setUpConfigServiceUrl() {
        System.setProperty("CONFIG_SERVICE_URL", externalServerUrl());
    }

    @AfterAll
    static void cleanUpConfigServiceUrl() {
        System.clearProperty("CONFIG_SERVICE_URL");
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.cloud.config.uri", AbstractIntegrationTest::externalServerUrl);
        registry.add("eureka.client.serviceUrl.defaultZone", AbstractIntegrationTest::externalServerUrl);
        registry.add("keycloak.auth-server-url", AbstractIntegrationTest::externalServerUrl);
    }

    @AfterEach
    protected void assertNoExternalRequests() {
        assertEquals(0, EXTERNAL_REQUEST_COUNT.get());
    }

    private static HttpServer createExternalHttpServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                EXTERNAL_REQUEST_COUNT.incrementAndGet();
                exchange.sendResponseHeaders(204, -1);
                exchange.close();
            });
            server.start();
            Runtime.getRuntime().addShutdownHook(new Thread(() -> server.stop(0)));
            return server;
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static String externalServerUrl() {
        return "http://127.0.0.1:" + EXTERNAL_HTTP_SERVER.getAddress().getPort();
    }
}
