package ru.erdc.isup.supportbot.ai.provider;

import feign.FeignException;
import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import ru.erdc.isup.supportbot.ai.client.CloudRuFeignClient;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;
import ru.erdc.isup.supportbot.ai.model.record.AnswerRequest;
import ru.erdc.isup.supportbot.ai.model.record.AnswerResult;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationRequest;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationResult;
import ru.erdc.isup.supportbot.ai.model.record.DraftRequest;
import ru.erdc.isup.supportbot.ai.model.record.DraftResult;
import ru.erdc.isup.supportbot.ai.model.record.ProviderDescriptor;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;
import ru.erdc.isup.supportbot.common.enumeration.EmbeddingProvider;
import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;

/** Production-адаптер прямого OpenAI-совместимого API Cloud.ru через Feign. */
@Service
@Profile("!test")
public class CloudRuAiProvider implements AiProvider {
    private static final int EMBEDDING_DIMENSIONS = 1024;

    private final SupportBotProperties properties;
    private final CloudRuFeignClient client;
    private final CloudRuRequestFactory requestFactory;
    private final CloudRuResponseMapper responseMapper;
    private final CloudRuTimeoutPolicy timeoutPolicy;
    private final ProviderDescriptor descriptor;

    /** Собирает адаптер и фиксирует профиль настроенных моделей. */
    public CloudRuAiProvider(SupportBotProperties properties, CloudRuFeignClient client,
                             CloudRuRequestFactory requestFactory, CloudRuResponseMapper responseMapper,
                             CloudRuTimeoutPolicy timeoutPolicy) {
        this.properties = properties;
        this.client = client;
        this.requestFactory = requestFactory;
        this.responseMapper = responseMapper;
        this.timeoutPolicy = timeoutPolicy;
        this.descriptor = new ProviderDescriptor(EmbeddingProvider.CLOUD_RU,
                properties.getCloudRu().getEmbeddingModel(), EMBEDDING_DIMENSIONS,
                properties.getCloudRu().getChatModel());
    }

    /** Возвращает дескриптор провайдера и моделей. */
    @Override
    public ProviderDescriptor descriptor() {
        return descriptor;
    }

    /** Классифицирует намерение пользователя. */
    @Override
    public ClassificationResult classify(ClassificationRequest request, Duration timeout) {
        return call(() -> responseMapper.classification(
                client.chat(requestFactory.classification(request),
                        timeoutPolicy.options(timeout, properties.getAi().getReadTimeout())),
                properties.getCloudRu().getChatModel()));
    }

    /** Формирует ответ пользователю. */
    @Override
    public AnswerResult answer(AnswerRequest request, Duration timeout) {
        return call(() -> responseMapper.answer(
                client.chat(requestFactory.answer(request),
                        timeoutPolicy.options(timeout, properties.getAi().getReadTimeout())),
                properties.getCloudRu().getChatModel()));
    }

    /** Формирует черновик выбранного типа. */
    @Override
    public DraftResult draft(DraftRequest request, Duration timeout) {
        return call(() -> responseMapper.draft(
                client.chat(requestFactory.draft(request),
                        timeoutPolicy.options(timeout, properties.getAi().getReadTimeout())),
                properties.getCloudRu().getChatModel()));
    }

    /** Подсчитывает токены фактического входа модели. */
    @Override
    public int countTokens(String text, Duration timeout) {
        return call(() -> responseMapper.tokenCount(client.tokenize(requestFactory.tokenize(text),
                timeoutPolicy.options(timeout, properties.getAi().getReadTimeout()))));
    }

    /** Получает embeddings для переданных текстов. */
    @Override
    public List<float[]> embed(List<String> texts, Duration timeout) {
        return call(() -> responseMapper.embeddings(
                client.embed(requestFactory.embeddings(texts),
                        timeoutPolicy.options(timeout, properties.getAi().getEmbeddingReadTimeout())),
                texts.size(), properties.getCloudRu().getEmbeddingModel(), EMBEDDING_DIMENSIONS));
    }

    private <T> T call(Supplier<T> operation) {
        try {
            return operation.get();
        } catch (ProviderException exception) {
            throw exception;
        } catch (FeignException exception) {
            if (exception.status() >= 200 && exception.status() < 400) {
                throw ProviderException.invalidResponse("Cloud вернул некорректное содержимое ответа");
            }
            throw new ProviderException(ProviderErrorCode.PROVIDER_UNAVAILABLE);
        } catch (RuntimeException exception) {
            throw ProviderException.invalidResponse("Ошибка обработки ответа Cloud");
        }
    }
}
