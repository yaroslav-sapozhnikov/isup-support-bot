package ru.erdc.isup.supportbot.ai.provider;

import java.time.Duration;
import java.util.List;
import ru.erdc.isup.supportbot.ai.model.record.AnswerRequest;
import ru.erdc.isup.supportbot.ai.model.record.AnswerResult;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationRequest;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationResult;
import ru.erdc.isup.supportbot.ai.model.record.DraftRequest;
import ru.erdc.isup.supportbot.ai.model.record.DraftResult;
import ru.erdc.isup.supportbot.ai.model.record.ProviderDescriptor;

/** Единая граница классификации, генерации, подсчёта токенов и embeddings. */
public interface AiProvider {
    /**
     * Возвращает дескриптор провайдера и моделей.
     */
    ProviderDescriptor descriptor();

    /**
     * Классифицирует намерение пользователя.
     * @param request Входной запрос операции.
     * @param timeout Оставшееся время вызова.
     */
    ClassificationResult classify(ClassificationRequest request, Duration timeout);

    /**
     * Формирует ответ пользователю.
     * @param request Входной запрос операции.
     * @param timeout Оставшееся время вызова.
     */
    AnswerResult answer(AnswerRequest request, Duration timeout);

    /**
     * Формирует черновик выбранного типа.
     * @param request Входной запрос операции.
     * @param timeout Оставшееся время вызова.
     */
    DraftResult draft(DraftRequest request, Duration timeout);

    /**
     * Подсчитывает токены фактического входа модели.
     * @param text Входной текст.
     * @param timeout Оставшееся время вызова.
     */
    int countTokens(String text, Duration timeout);

    /**
     * Получает embeddings для переданных текстов.
     * @param timeout Оставшееся время вызова.
     */
    List<float[]> embed(List<String> texts, Duration timeout);
}
