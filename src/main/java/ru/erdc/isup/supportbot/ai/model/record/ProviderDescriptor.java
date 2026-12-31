package ru.erdc.isup.supportbot.ai.model.record;

import ru.erdc.isup.supportbot.common.enumeration.EmbeddingProvider;

/** Параметры моделей выбранного провайдера. */
public record ProviderDescriptor(
        EmbeddingProvider embeddingProvider,
        String embeddingModel,
        int embeddingDimensions,
        String configuredChatModel) {
}
