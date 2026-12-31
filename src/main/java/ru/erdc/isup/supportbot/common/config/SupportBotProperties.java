package ru.erdc.isup.supportbot.common.config;

import java.time.Duration;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Типизированные пределы диалога, вызовов провайдера и корпуса знаний. */
@Getter
@Setter
@ConfigurationProperties("support-bot")
public class SupportBotProperties {
    /** Подключение к OpenAI-совместимому API Cloud.ru. */
    private CloudRu cloudRu = new CloudRu();
    /** Тайм-ауты и лимиты AI. */
    private Ai ai = new Ai();
    /** Ограничения истории диалога. */
    private Dialog dialog = new Dialog();
    /** Параметры базы знаний. */
    private Knowledge knowledge = new Knowledge();

    /** Параметры подключения к Cloud.ru. */
    @Getter
    @Setter
    public static class CloudRu {
        /** Базовый URL API, включая необязательный суффикс /v1. */
        private String baseUrl;
        /** Ключ доступа к Cloud.ru. */
        private String apiKey;
        /** Идентификатор chat-модели. */
        private String chatModel;
        /** Идентификатор модели embeddings. */
        private String embeddingModel;
    }

    /** Тайм-ауты и лимит prompt для вызовов AI. */
    @Getter
    @Setter
    public static class Ai {
        /** Тайм-аут установления соединения. */
        private Duration connectTimeout = Duration.ofSeconds(5);
        /** Тайм-аут чтения ответа провайдера. */
        private Duration readTimeout = Duration.ofSeconds(45);
        /** Тайм-аут получения embeddings. */
        private Duration embeddingReadTimeout = Duration.ofSeconds(60);
        /** Общий предел длительности операции. */
        private Duration operationTimeout = Duration.ofSeconds(150);
        /** Максимальная длина prompt в символах. */
        private int promptMaxChars = 16000;
    }

    /** Ограничения истории диалога. */
    @Getter
    @Setter
    public static class Dialog {
        /** Число последних пар USER → BOT в контексте. */
        private int historyPairs = 6;
    }

    /** Параметры поиска и подготовки базы знаний. */
    @Getter
    @Setter
    public static class Knowledge {
        /** Признак включения функции. */
        private boolean enabled = true;
        /** Максимальное число кандидатов поиска. */
        private int topK = 5;
        /** Минимальное сходство кандидата. */
        private double similarityThreshold = 0.60;
        /** Максимальный размер фрагмента в токенах. */
        private int maxChunkTokens = 500;
        /** Максимальный размер запроса в токенах. */
        private int maxQueryTokens = 512;
        /** Размер пакета вызова embeddings. */
        private int embeddingBatchSize = 16;
    }
}
