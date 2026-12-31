package ru.erdc.isup.supportbot.ai.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import feign.Request;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuChatRequest;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuChatResponse;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuEmbeddingRequest;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuEmbeddingResponse;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuMessage;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuTokenizeRequest;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuTokenizeResponse;
import ru.erdc.isup.supportbot.ai.config.CloudRuFeignConfig;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CloudRuFeignClientTest {
    private final Map<String, String> authorizationByPath = new ConcurrentHashMap<>();
    private final Map<String, String> contentTypeByPath = new ConcurrentHashMap<>();
    private HttpServer server;
    private CloudRuFeignClient client;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            authorizationByPath.put(path, exchange.getRequestHeaders().getFirst("Authorization"));
            contentTypeByPath.put(path, exchange.getRequestHeaders().getFirst("Content-Type"));
            String body = switch (path) {
                case "/v1/chat/completions" -> "{\"model\":\"chat-version\",\"choices\":[{\"index\":0,"
                        + "\"message\":{\"role\":\"assistant\",\"content\":\"{\\\"answer\\\":\\\"ok\\\"}\"}}]}";
                case "/v1/embeddings" -> "{\"model\":\"embed-model\",\"data\":[{\"index\":0,"
                        + "\"embedding\":[0.25,0.75]}]}";
                case "/tokenize" -> "{\"count\":12,\"max_model_len\":8192,\"tokens\":[],\"token_strs\":[]}";
                default -> null;
            };
            if (body == null) {
                exchange.sendResponseHeaders(404, -1);
            } else {
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
            exchange.close();
        });
        server.start();

        SupportBotProperties properties = new SupportBotProperties();
        properties.getCloudRu().setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/v1/");
        properties.getCloudRu().setApiKey("test-cloud-key");
        client = new CloudRuFeignConfig().cloudRuFeignClient(properties, new ObjectMapper());
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void callsChatEmbeddingsAndRootTokenizeWithBearerAndTypedResponses() {
        Request.Options options = new Request.Options(100, TimeUnit.MILLISECONDS,
                500, TimeUnit.MILLISECONDS, false);

        CloudRuChatResponse chat = client.chat(new CloudRuChatRequest("chat-model", 0.2,
                List.of(new CloudRuMessage("user", "вопрос")), null), options);
        CloudRuEmbeddingResponse embeddings = client.embed(
                new CloudRuEmbeddingRequest("embed-model", List.of("текст")), options);
        CloudRuTokenizeResponse tokenCount = client.tokenize(
                new CloudRuTokenizeRequest("embed-model", "текст"), options);

        assertEquals("chat-version", chat.model());
        assertEquals("{\"answer\":\"ok\"}", chat.choices().getFirst().message().content());
        assertEquals(0, embeddings.data().getFirst().index());
        assertEquals(0.25f, embeddings.data().getFirst().embedding()[0]);
        assertEquals(BigDecimal.valueOf(12), tokenCount.count());
        for (String path : List.of("/v1/chat/completions", "/v1/embeddings", "/tokenize")) {
            assertEquals("Bearer test-cloud-key", authorizationByPath.get(path), path);
            assertEquals("application/json", contentTypeByPath.get(path), path);
        }
    }
}
