package ru.erdc.isup.supportbot.message.service;



import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import ru.erdc.isup.supportbot.ai.model.record.AnswerResult;
import ru.erdc.isup.supportbot.ai.model.record.AnswerSource;
import ru.erdc.isup.supportbot.ai.model.record.DialogAiContext;
import ru.erdc.isup.supportbot.ai.model.record.DialogHistoryPair;
import ru.erdc.isup.supportbot.ai.prompt.PromptRegistry;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;
import ru.erdc.isup.supportbot.ai.model.record.ScenarioState;
import ru.erdc.isup.supportbot.ai.provider.ScriptedAiProvider;
import ru.erdc.isup.supportbot.ai.model.record.SearchCandidate;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;
import ru.erdc.isup.supportbot.knowledge.model.record.KnowledgeSearchResult;
import ru.erdc.isup.supportbot.message.model.record.ConsultationOutcome;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Формирование ответа без базы знаний")
class ConsultationServiceTest {
    private ScriptedAiProvider provider;
    private ConsultationService service;
    private SupportBotProperties properties;

    @BeforeEach
    void setUp() {
        provider = new ScriptedAiProvider();
        properties = new SupportBotProperties();
        properties.getAi().setPromptMaxChars(16000);
        service = new ConsultationService(provider, promptRegistry(), properties, new ObjectMapper());
    }

    @Test
    @DisplayName("Direct ANSWER использует direct prompt и сохраняет пустые источники и версии")
    void directAnswerHasNoSourcesOrKnowledgeVersions() {
        provider.scriptAnswer(new AnswerResult(Action.ANSWER, "Ответ по общим знаниям", List.of(), null, "Stub"));

        ConsultationOutcome outcome = service.answerWithoutKnowledge(context("Вопрос"), Duration.ofSeconds(1));

        assertEquals(Action.ANSWER, outcome.action());
        assertEquals("Ответ по общим знаниям", outcome.text());
        assertEquals(List.of(), outcome.sources());
        assertEquals(List.of(), outcome.knowledgeDocumentIds());
        assertEquals("Stub", outcome.chatModel());
        assertEquals("direct", provider.lastAnswerRequest().systemPrompt());
        assertEquals(List.of(), provider.lastAnswerRequest().passedCandidates());
        assertEquals(1, provider.answerCalls());
    }

    @Test
    @DisplayName("Direct ASK и REFUSE сохраняют допустимые действия без источников")
    void directClarificationAndRefusalAreAccepted() {
        provider.scriptAnswer(new AnswerResult(Action.ASK_CLARIFICATION, "Какой отчёт имеется в виду?", List.of(), null, "Stub"));
        provider.scriptAnswer(new AnswerResult(Action.REFUSE, "Не могу ответить достоверно.", List.of(),
                RefusalReason.MODEL_NO_SUPPORT, "Stub"));

        ConsultationOutcome ask = service.answerWithoutKnowledge(context("Уточнение"), Duration.ofSeconds(1));
        ConsultationOutcome refuse = service.answerWithoutKnowledge(context("Другой вопрос"), Duration.ofSeconds(1));

        assertEquals(Action.ASK_CLARIFICATION, ask.action());
        assertEquals("Какой отчёт имеется в виду?", ask.text());
        assertEquals(Action.REFUSE, refuse.action());
        assertEquals(RefusalReason.MODEL_NO_SUPPORT, refuse.refusalReason());
        assertEquals(List.of(), refuse.sources());
    }

    @Test
    @DisplayName("Любой источник direct-ответа отклоняется как неверный ответ провайдера")
    void directAnswerWithSourceIsRejected() {
        provider.scriptAnswer(new AnswerResult(Action.ANSWER, "Ответ", List.of(
                new AnswerSource(UUID.randomUUID(), "Цитата")), null, "Stub"));

        ProviderException exception = assertThrows(ProviderException.class,
                () -> service.answerWithoutKnowledge(context("Вопрос"), Duration.ofSeconds(1)));

        assertEquals(ProviderErrorCode.PROVIDER_INVALID_RESPONSE, exception.errorCode());
        assertEquals("PROVIDER_INVALID_RESPONSE:Ответ без базы знаний не должен содержать источники", exception.getMessage());
    }

    @Test
    @DisplayName("Неизвестное действие и ответ длиннее 4000 символов отклоняются")
    void invalidActionAndTooLongAnswerAreRejected() {
        provider.scriptAnswer(new AnswerResult(null, "Ответ", List.of(), null, "Stub"));
        provider.scriptAnswer(new AnswerResult(Action.ANSWER, "x".repeat(4001), List.of(), null, "Stub"));

        ProviderException unknown = assertThrows(ProviderException.class,
                () -> service.answerWithoutKnowledge(context("Вопрос"), Duration.ofSeconds(1)));
        ProviderException tooLong = assertThrows(ProviderException.class,
                () -> service.answerWithoutKnowledge(context("Вопрос"), Duration.ofSeconds(1)));
        assertEquals(ProviderErrorCode.PROVIDER_INVALID_RESPONSE, unknown.errorCode());
        assertEquals(ProviderErrorCode.PROVIDER_INVALID_RESPONSE, tooLong.errorCode());
    }

    @Test
    @DisplayName("Prompt сверх согласованного лимита даёт отказ без вызова и без обрезки")
    void oversizedPromptIsRefusedWithoutProviderCall() {
        properties.getAi().setPromptMaxChars(100);
        String original = "x".repeat(200);

        ConsultationOutcome outcome = service.answerWithoutKnowledge(context(original), Duration.ofSeconds(1));

        assertEquals(Action.REFUSE, outcome.action());
        assertEquals(RefusalReason.PROMPT_LIMIT_EXCEEDED, outcome.refusalReason());
        assertEquals(List.of(), outcome.knowledgeDocumentIds());
        assertEquals(List.of(), outcome.sources());
        assertEquals(0, provider.answerCalls());
        assertEquals("Контекст диалога слишком длинный. Начните новый диалог и кратко повторите вопрос.",
                outcome.text());
        assertFalse(outcome.text().contains("инструкции"));
    }

    @Test
    @DisplayName("RAG ANSWER сохраняет rank/similarity/section из фактически переданного кандидата")
    void ragAnswerUsesValidatedPassedCandidate() {
        SearchCandidate candidate = candidate(1, "Раздел", "Срок отчёта — пятый рабочий день.");
        provider.scriptAnswer(new AnswerResult(Action.ANSWER, "Заполните до пятого дня.",
                List.of(new AnswerSource(candidate.chunkId(), "пятый рабочий день")), null, "Stub"));

        ConsultationOutcome outcome = service.answer(context("Какой срок?"), search(List.of(candidate)),
                Duration.ofSeconds(1));

        assertEquals(Action.ANSWER, outcome.action());
        assertEquals(1, outcome.sources().size());
        assertEquals(candidate, outcome.sources().getFirst().candidate());
        assertEquals("пятый рабочий день", outcome.sources().getFirst().quote());
        assertEquals(List.of(candidate.documentId()), outcome.knowledgeDocumentIds());
        assertEquals("answer", provider.lastAnswerRequest().systemPrompt());
        assertEquals(List.of(candidate), provider.lastAnswerRequest().passedCandidates());
    }

    @Test
    @DisplayName("NO_ACTIVE и LOW_SIMILARITY дают детерминированный REFUSE без второго chat-вызова")
    void emptySearchIsRefusedWithoutGenerator() {
        ConsultationOutcome noActive = service.answer(context("Вопрос"),
                new KnowledgeSearchResult(List.of(), List.of(), RefusalReason.NO_ACTIVE_KNOWLEDGE), Duration.ofSeconds(1));
        ConsultationOutcome lowSimilarity = service.answer(context("Вопрос"),
                new KnowledgeSearchResult(List.of(UUID.randomUUID()), List.of(), RefusalReason.LOW_SIMILARITY),
                Duration.ofSeconds(1));

        for (ConsultationOutcome outcome : List.of(noActive, lowSimilarity)) {
            assertEquals(Action.REFUSE, outcome.action());
            assertTrue(outcome.sources().isEmpty());
            assertEquals("В активной версии инструкции я не нашёл достаточного основания для ответа. "
                    + "Могу помочь сформулировать вопрос специалисту.", outcome.text());
        }
        assertEquals(RefusalReason.NO_ACTIVE_KNOWLEDGE, noActive.refusalReason());
        assertEquals(RefusalReason.LOW_SIMILARITY, lowSimilarity.refusalReason());
        assertEquals(0, provider.answerCalls());
    }

    @Test
    @DisplayName("Чужой chunkId, дубль, отсутствие и несовпадение цитаты дают SOURCE_VALIDATION_FAILED")
    void invalidRagSourcesBecomeDeterministicRefusal() {
        SearchCandidate candidate = candidate(1, "Раздел", "Точная цитата");
        List<AnswerResult> invalid = List.of(
                new AnswerResult(Action.ANSWER, "Ответ", List.of(new AnswerSource(UUID.randomUUID(), "Точная цитата")),
                        null, "Stub"),
                new AnswerResult(Action.ANSWER, "Ответ", List.of(
                        new AnswerSource(candidate.chunkId(), "Точная"),
                        new AnswerSource(candidate.chunkId(), "Точная цитата")), null, "Stub"),
                new AnswerResult(Action.ANSWER, "Ответ", List.of(), null, "Stub"),
                new AnswerResult(Action.ANSWER, "Ответ",
                        List.of(new AnswerSource(candidate.chunkId(), "Другая цитата")), null, "Stub"),
                new AnswerResult(Action.ANSWER, "Ответ",
                        List.of(new AnswerSource(candidate.chunkId(), "я".repeat(1001))), null, "Stub"));

        for (AnswerResult result : invalid) {
            provider.scriptAnswer(result);
        }
        for (int index = 0; index < invalid.size(); index++) {
            ConsultationOutcome outcome = service.answer(context("Вопрос"), search(List.of(candidate)),
                    Duration.ofSeconds(1));
            assertEquals(Action.REFUSE, outcome.action());
            assertEquals(RefusalReason.SOURCE_VALIDATION_FAILED, outcome.refusalReason());
            assertTrue(outcome.sources().isEmpty());
        }
        assertEquals(invalid.size(), provider.answerCalls());
    }

    @Test
    @DisplayName("Prompt limit отбрасывает кандидатов с конца и проверяет только фактически переданные")
    void promptLimitDropsCandidatesFromEnd() {
        properties.getAi().setPromptMaxChars(450);
        SearchCandidate first = candidate(1, "Короткий", "Срок");
        SearchCandidate second = candidate(2, "Длинный", "я".repeat(1000));
        provider.scriptAnswer(new AnswerResult(Action.ANSWER, "Ответ",
                List.of(new AnswerSource(first.chunkId(), "Срок")), null, "Stub"));

        ConsultationOutcome outcome = service.answer(context("Вопрос"), search(List.of(first, second)),
                Duration.ofSeconds(1));

        assertEquals(Action.ANSWER, outcome.action());
        assertEquals(List.of(first), provider.lastAnswerRequest().passedCandidates());
        assertEquals(first, outcome.sources().getFirst().candidate());
    }

    @Test
    @DisplayName("Первый кандидат сверх лимита даёт PROMPT_LIMIT_EXCEEDED без вызова и обрезки")
    void firstCandidateOverPromptLimitIsRefused() {
        properties.getAi().setPromptMaxChars(100);
        SearchCandidate candidate = candidate(1, "Раздел", "я".repeat(200));

        ConsultationOutcome outcome = service.answer(context("Вопрос"), search(List.of(candidate)),
                Duration.ofSeconds(1));

        assertEquals(Action.REFUSE, outcome.action());
        assertEquals(RefusalReason.PROMPT_LIMIT_EXCEEDED, outcome.refusalReason());
        assertEquals(0, provider.answerCalls());
        assertTrue(outcome.sources().isEmpty());
    }

    @Test
    @DisplayName("RAG ASK и MODEL_NO_SUPPORT проходят без источников, неверное действие отклоняется")
    void ragClarificationRefusalAndInvalidActionAreValidated() {
        provider.scriptAnswer(new AnswerResult(Action.ASK_CLARIFICATION, "Какой именно отчёт?", List.of(),
                null, "Stub"));
        provider.scriptAnswer(new AnswerResult(Action.REFUSE, "Недостаточно основания", List.of(),
                RefusalReason.MODEL_NO_SUPPORT, "Stub"));
        provider.scriptAnswer(new AnswerResult(null, "Ответ", List.of(), null, "Stub"));
        SearchCandidate candidate = candidate(1, "Раздел", "Текст");

        ConsultationOutcome ask = service.answer(context("Вопрос"), search(List.of(candidate)), Duration.ofSeconds(1));
        ConsultationOutcome refuse = service.answer(context("Вопрос"), search(List.of(candidate)), Duration.ofSeconds(1));

        assertEquals(Action.ASK_CLARIFICATION, ask.action());
        assertEquals(Action.REFUSE, refuse.action());
        assertEquals(RefusalReason.MODEL_NO_SUPPORT, refuse.refusalReason());
        assertThrows(ProviderException.class,
                () -> service.answer(context("Вопрос"), search(List.of(candidate)), Duration.ofSeconds(1)));
    }

    private SearchCandidate candidate(int rank, String title, String content) {
        return new SearchCandidate(UUID.randomUUID(), UUID.randomUUID(), rank, 0.9, title, content);
    }

    private KnowledgeSearchResult search(List<SearchCandidate> candidates) {
        return new KnowledgeSearchResult(candidates.stream().map(SearchCandidate::documentId).distinct().sorted().toList(),
                candidates, null);
    }

    private DialogAiContext context(String text) {
        return new DialogAiContext(List.of(new DialogHistoryPair("Прежний вопрос", "Прежний ответ")),
                new ScenarioState(null, false, 0), text);
    }

    private PromptRegistry promptRegistry() {
        return new PromptRegistry(resource("classification.md", "classification"),
                resource("consultation-answer.md", "answer"), resource("direct-answer.md", "direct"),
                resource("bug-report-draft.md", "bug"), resource("escalation-draft.md", "escalation"));
    }

    private Resource resource(String name, String content) {
        return new ByteArrayResource(content.getBytes(StandardCharsets.UTF_8)) {
            @Override
            public String getFilename() {
                return name;
            }
        };
    }
}
