package ru.erdc.isup.supportbot.ai.client;

import feign.Request;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuChatRequest;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuChatResponse;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuEmbeddingRequest;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuEmbeddingResponse;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuTokenizeRequest;
import ru.erdc.isup.supportbot.ai.client.dto.CloudRuTokenizeResponse;

/** Feign-вызовы OpenAI-совместимого API и tokenize Cloud.ru. */
public interface CloudRuFeignClient {

    /** Создаёт chat completion. */
    @PostMapping("/v1/chat/completions")
    CloudRuChatResponse chat(@RequestBody CloudRuChatRequest request, Request.Options options);

    /** Создаёт пакет embeddings. */
    @PostMapping("/v1/embeddings")
    CloudRuEmbeddingResponse embed(@RequestBody CloudRuEmbeddingRequest request, Request.Options options);

    /** Подсчитывает токены входного текста. */
    @PostMapping("/tokenize")
    CloudRuTokenizeResponse tokenize(@RequestBody CloudRuTokenizeRequest request, Request.Options options);
}
