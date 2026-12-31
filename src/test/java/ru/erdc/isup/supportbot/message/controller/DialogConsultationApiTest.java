package ru.erdc.isup.supportbot.message.controller;



import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtBearerTokenAuthenticationConverter;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.erdc.isup.supportbot.AbstractIntegrationTest;
import ru.erdc.isup.supportbot.ai.model.record.AnswerResult;
import ru.erdc.isup.supportbot.ai.model.record.AnswerSource;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationResult;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;
import ru.erdc.isup.supportbot.ai.exception.ProviderResponseException;
import ru.erdc.isup.supportbot.ai.provider.ScriptedAiProvider;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.ClarificationResult;
import ru.erdc.isup.supportbot.common.enumeration.Intent;
import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;
import ru.erdc.isup.supportbot.common.exception.KnowledgeOperationException;
import ru.erdc.isup.supportbot.knowledge.dto.KnowledgeChunkReadDto;
import ru.erdc.isup.supportbot.knowledge.enumeration.KnowledgeDocumentStatus;
import ru.erdc.isup.supportbot.knowledge.model.KnowledgeChunk;
import ru.erdc.isup.supportbot.knowledge.repository.KnowledgeChunkRepository;
import ru.erdc.isup.supportbot.knowledge.repository.KnowledgeDocumentRepository;
import ru.erdc.isup.supportbot.knowledge.service.KnowledgeDocumentService;
import ru.erdc.isup.supportbot.message.dto.MessagePairReadDto;
import ru.erdc.isup.supportbot.message.dto.MessageReadDto;
import ru.erdc.isup.supportbot.message.dto.MessageSourceReadDto;
import ru.erdc.isup.supportbot.message.enumeration.AnswerType;
import ru.erdc.isup.supportbot.message.service.DialogService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@TestPropertySource(properties = "support-bot.knowledge.enabled=false")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("Сквозные консультации без базы знаний")
class DialogConsultationApiTest extends AbstractIntegrationTest {
    private static final String OWNER = "10000000-0000-4000-8000-0000000000a5";
    private static final String MARKDOWN_FOR_API = "# Отчёты\n\nЗаполните отчёт до пятого рабочего дня.";

    @Autowired
    private DialogService dialogService;
    @Autowired
    private ScriptedAiProvider provider;
    @Autowired
    private SupportBotProperties properties;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private KnowledgeDocumentService knowledgeService;
    @Autowired
    private KnowledgeChunkRepository chunks;
    @Autowired
    private KnowledgeDocumentRepository knowledgeDocuments;

    @AfterEach
    void resetProvider() {
        provider.reset();
        properties.getKnowledge().setEnabled(false);
        jdbcTemplate.update("DELETE FROM support_bot.request WHERE reporter_keycloak_id = ?", OWNER);
        jdbcTemplate.update("DELETE FROM support_bot.message_source WHERE message_id IN (SELECT id FROM support_bot.message WHERE dialog_id IN (SELECT id FROM support_bot.dialog WHERE owner_keycloak_id = ?))", OWNER);
        jdbcTemplate.update("DELETE FROM support_bot.message WHERE author = 'BOT' AND dialog_id IN (SELECT id FROM support_bot.dialog WHERE owner_keycloak_id = ?)", OWNER);
        jdbcTemplate.update("DELETE FROM support_bot.message WHERE dialog_id IN (SELECT id FROM support_bot.dialog WHERE owner_keycloak_id = ?)", OWNER);
        jdbcTemplate.update("DELETE FROM support_bot.dialog WHERE owner_keycloak_id = ?", OWNER);
        jdbcTemplate.update("DELETE FROM support_bot.knowledge_chunk");
        jdbcTemplate.update("DELETE FROM support_bot.knowledge_document");
    }

    @Test
    @DisplayName("Direct CONSULTATION сохраняет AI metadata и не вызывает embeddings")
    void directAnswerPersistsMetadataWithoutEmbeddingCalls() {
        UUID requestId = UUID.randomUUID();
        provider.scriptClassification(classification(Intent.CONSULTATION, Action.ANSWER,
                ClarificationResult.NOT_APPLICABLE));
        provider.scriptAnswer(new AnswerResult(Action.ANSWER, "Ответ по общим знаниям", List.of(), null, "Stub"));

        MessagePairReadDto result = dialogService.createDialog(OWNER, requestId, "Как заполнить отчёт?");
        MessageReadDto user = result.messages().get(0);
        MessageReadDto bot = result.messages().get(1);

        assertEquals(AnswerType.AI, bot.answerType());
        assertEquals(Intent.CONSULTATION, bot.intent());
        assertEquals(new BigDecimal("0.9100"), bot.confidence());
        assertEquals(Action.ANSWER, bot.action());
        assertEquals("Stub", bot.chatModel());
        assertEquals("m3-v2", bot.promptBundleVersion());
        assertEquals(List.of(), bot.knowledgeDocumentIds());
        assertEquals(List.of(), bot.sources());
        assertEquals(1, provider.classificationCalls());
        assertEquals(1, provider.answerCalls());
        assertEquals(0, provider.tokenCountCalls());
        assertEquals(0, provider.embeddingCalls());
        assertEquals(64, jdbcTemplate.queryForObject(
                "SELECT char_length(prompt_bundle_checksum) FROM support_bot.message WHERE id = ?",
                Integer.class, bot.id()));
    }

    @Test
    @DisplayName("Ошибка API не расходует попытку, третий FAILED готовит эскалацию без заявки")
    void clarificationSeriesKeepsFailureCountAcrossProviderError() {
        provider.scriptClassification(classification(Intent.CONSULTATION, Action.ASK_CLARIFICATION,
                ClarificationResult.NOT_APPLICABLE));
        MessagePairReadDto first = dialogService.createDialog(OWNER, UUID.randomUUID(), "Не понятен вопрос");
        UUID dialogId = first.dialog().dialogId();
        provider.scriptClassification(classification(Intent.CONSULTATION, Action.ASK_CLARIFICATION,
                ClarificationResult.FAILED));
        MessagePairReadDto failure1 = dialogService.sendMessage(OWNER, dialogId, "Не знаю");
        assertEquals(Action.ASK_CLARIFICATION, failure1.messages().get(1).action());
        assertEquals(1, scenario(dialogId, "clarification_failures"));

        provider.scriptClassificationError(ProviderErrorCode.PROVIDER_UNAVAILABLE);
        ProviderResponseException error = assertThrows(ProviderResponseException.class,
                () -> dialogService.sendMessage(OWNER, dialogId, "Всё ещё не знаю"));
        assertEquals(ProviderErrorCode.PROVIDER_UNAVAILABLE, error.errorCode());
        assertEquals(1, scenario(dialogId, "clarification_failures"));

        provider.scriptClassification(classification(Intent.CONSULTATION, Action.ASK_CLARIFICATION,
                ClarificationResult.FAILED));
        assertEquals(2, scenarioAfterSend(dialogId));
        provider.scriptClassification(classification(Intent.CONSULTATION, Action.ASK_CLARIFICATION,
                ClarificationResult.FAILED));
        MessagePairReadDto third = dialogService.sendMessage(OWNER, dialogId, "Нет данных");
        MessageReadDto bot = third.messages().get(1);
        assertEquals(Action.OFFER_ESCALATION, bot.action());
        assertEquals(Intent.ESCALATION.name(), scenarioName(dialogId));
        assertTrue(bot.text().contains("переписка будет закрыта"));
        assertEquals(0, provider.answerCalls());
        assertEquals(0, provider.draftCalls());
        assertEquals(0, count("SELECT COUNT(*) FROM support_bot.request WHERE status = 'FORMING'"));
    }

    @Test
    @DisplayName("FAILED + REFUSE на первой попытке возвращает вопрос без генерации и причины отказа")
    void failedRefusalOnFirstAttemptAsksWithoutGenerator() {
        assertFailedActionBypassesGenerator(Intent.CLARIFICATION, Action.REFUSE, 0);
    }

    @Test
    @DisplayName("FAILED + ANSWER на первой попытке возвращает вопрос без генерации")
    void failedAnswerOnFirstAttemptAsksWithoutGenerator() {
        assertFailedActionBypassesGenerator(Intent.CONSULTATION, Action.ANSWER, 0);
    }

    @Test
    @DisplayName("FAILED + REFUSE на третьей попытке готовит эскалацию без OUT_OF_SCOPE")
    void failedRefusalOnThirdAttemptEscalatesWithoutRefusalReason() {
        assertFailedActionBypassesGenerator(Intent.CLARIFICATION, Action.REFUSE, 2);
    }

    @Test
    @DisplayName("FAILED + ANSWER на третьей попытке готовит эскалацию без генерации")
    void failedAnswerOnThirdAttemptEscalatesWithoutGenerator() {
        assertFailedActionBypassesGenerator(Intent.CONSULTATION, Action.ANSWER, 2);
    }

    @Test
    @DisplayName("BUG_REPORT и ESCALATION вызывают только draft, OUT_OF_SCOPE не вызывает генератор и RAG")
    void nonConsultationIntentsDoNotCallAnswerGenerator() {
        provider.scriptClassification(classification(Intent.BUG_REPORT, Action.DRAFT_BUG_REPORT,
                ClarificationResult.NOT_APPLICABLE));
        MessageReadDto bug = dialogService.createDialog(OWNER, UUID.randomUUID(), "Ошибка в отчёте").messages().get(1);
        provider.scriptClassification(classification(Intent.ESCALATION, Action.DRAFT_ESCALATION,
                ClarificationResult.NOT_APPLICABLE));
        MessageReadDto escalation = dialogService.createDialog(OWNER, UUID.randomUUID(), "Нужен специалист").messages().get(1);
        provider.scriptClassification(classification(Intent.CLARIFICATION, Action.REFUSE,
                ClarificationResult.NOT_APPLICABLE));
        MessageReadDto refusal = dialogService.createDialog(OWNER, UUID.randomUUID(), "Какая погода?").messages().get(1);

        assertEquals(Action.OFFER_BUG_REPORT, bug.action());
        assertEquals(Action.OFFER_ESCALATION, escalation.action());
        assertEquals(Action.REFUSE, refusal.action());
        assertEquals(AnswerType.REFUSAL, refusal.answerType());
        assertEquals(RefusalReason.OUT_OF_SCOPE, refusal.refusalReason());
        assertEquals(0, provider.answerCalls());
        assertEquals(0, provider.draftCalls());
        assertEquals(0, provider.tokenCountCalls());
        assertEquals(0, provider.embeddingCalls());
    }

    @Test
    @DisplayName("Сохранённый 502 повторяется после CLOSED без нового вызова")
    void storedInvalidResponseIsReplayedAfterClose() throws Exception {
        provider.scriptClassificationError(ProviderErrorCode.PROVIDER_INVALID_RESPONSE);
        UUID requestId = UUID.randomUUID();
        MvcResult original = postCreate(requestId, "Вопрос")
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("PROVIDER_INVALID_RESPONSE"))
                .andExpect(jsonPath("$.dialogId").exists())
                .andExpect(jsonPath("$.requestId").doesNotExist())
                .andReturn();
        JsonNode body = objectMapper.readTree(original.getResponse().getContentAsByteArray());
        UUID dialogId = UUID.fromString(body.at("/dialogId").asText());
        assertEquals("ERROR", jdbcTemplate.queryForObject(
                "SELECT answer_type FROM support_bot.message WHERE dialog_id = ? AND author = 'BOT'",
                String.class, dialogId));
        dialogService.closeDialog(OWNER, dialogId);

        postCreate(requestId, "Вопрос")
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("PROVIDER_INVALID_RESPONSE"))
                .andExpect(jsonPath("$.dialogId").value(dialogId.toString()));
        assertEquals(1, provider.classificationCalls());
        assertEquals(2, count("SELECT COUNT(*) FROM support_bot.message WHERE dialog_id = ?", dialogId));
    }

    @Test
    @DisplayName("Сохранённый 503 и повтор после смены свойства не меняют исход")
    void storedUnavailableOutcomeSurvivesKnowledgePropertyChange() {
        provider.scriptClassificationError(ProviderErrorCode.PROVIDER_UNAVAILABLE);
        UUID requestId = UUID.randomUUID();
        ProviderResponseException original = assertThrows(ProviderResponseException.class,
                () -> dialogService.createDialog(OWNER, requestId, "Вопрос"));
        assertEquals(ProviderErrorCode.PROVIDER_UNAVAILABLE, original.errorCode());

        properties.getKnowledge().setEnabled(true);
        ProviderResponseException repeated = assertThrows(ProviderResponseException.class,
                () -> dialogService.createDialog(OWNER, requestId, "Вопрос"));

        assertEquals(original.dialogId(), repeated.dialogId());
        assertEquals(1, provider.classificationCalls());
        assertEquals(0, provider.answerCalls());
    }

    @Test
    @DisplayName("RAG ANSWER сохраняет источник из БД и восстанавливает его после перечитывания и CLOSED")
    void ragAnswerPersistsAndReplaysVerifiedSource() {
        properties.getKnowledge().setEnabled(true);
        float[] vector = vector(1, 0);
        KnowledgeChunk chunk = createKnowledge(vector);
        provider.scriptClassification(classification(Intent.CONSULTATION, Action.ANSWER,
                ClarificationResult.NOT_APPLICABLE));
        provider.scriptAnswer(new AnswerResult(Action.ANSWER, "Заполните до пятого дня.",
                List.of(new AnswerSource(chunk.getId(), "пятого рабочего дня")), null, "Stub"));
        provider.scriptEmbeddings(List.of(vector));
        UUID requestId = UUID.randomUUID();

        MessagePairReadDto result = dialogService.createDialog(OWNER, requestId, "Какой срок отчёта?");
        MessageReadDto bot = result.messages().get(1);

        assertEquals(Action.ANSWER, bot.action());
        assertEquals(List.of(chunk.getDocumentId()), bot.knowledgeDocumentIds());
        assertEquals(1, bot.sources().size());
        var source = bot.sources().getFirst();
        assertEquals(chunk.getId(), source.chunkId());
        assertEquals(1, source.rank());
        assertEquals(1.0, source.similarity().doubleValue(), 0.0001);
        assertEquals("пятого рабочего дня", source.quote());
        assertEquals("Учебная инструкция", source.documentTitle());
        assertEquals(1, count("SELECT COUNT(*) FROM support_bot.message_source WHERE message_id = ?", bot.id()));

        MessageReadDto reread = dialogService.readDialog(OWNER, result.dialog().dialogId()).messages().get(1);
        assertEquals(source, reread.sources().getFirst());
        dialogService.closeDialog(OWNER, result.dialog().dialogId());
        MessagePairReadDto replay = dialogService.createDialog(OWNER, requestId, "Какой срок отчёта?");
        assertEquals(source, replay.messages().get(1).sources().getFirst());
        assertEquals(1, provider.answerCalls());
    }

    @Test
    @DisplayName("NO_ACTIVE и LOW_SIMILARITY сохраняют снимок и не вызывают генератор")
    void ragEmptySearchProducesDeterministicRefusals() {
        properties.getKnowledge().setEnabled(true);
        provider.scriptClassification(classification(Intent.CONSULTATION, Action.ANSWER,
                ClarificationResult.NOT_APPLICABLE));
        MessageReadDto noActive = dialogService.createDialog(OWNER, UUID.randomUUID(), "Вопрос").messages().get(1);
        assertEquals(Action.REFUSE, noActive.action());
        assertEquals(RefusalReason.NO_ACTIVE_KNOWLEDGE, noActive.refusalReason());
        assertEquals(List.of(), noActive.knowledgeDocumentIds());

        KnowledgeChunk chunk = createKnowledge(vector(0, 1));
        provider.scriptClassification(classification(Intent.CONSULTATION, Action.ANSWER,
                ClarificationResult.NOT_APPLICABLE));
        provider.scriptEmbeddings(List.of(vector(1, 0)));
        MessageReadDto low = dialogService.createDialog(OWNER, UUID.randomUUID(), "Вопрос").messages().get(1);

        assertEquals(RefusalReason.LOW_SIMILARITY, low.refusalReason());
        assertEquals(List.of(chunk.getDocumentId()), low.knowledgeDocumentIds());
        assertEquals(0, provider.answerCalls());
    }

    @Test
    @DisplayName("Вымышленный chunkId даёт REFUSE без message_source")
    void invalidRagSourceDoesNotPersistMessageSource() {
        properties.getKnowledge().setEnabled(true);
        float[] vector = vector(1, 0);
        KnowledgeChunk chunk = createKnowledge(vector);
        provider.scriptClassification(classification(Intent.CONSULTATION, Action.ANSWER,
                ClarificationResult.NOT_APPLICABLE));
        provider.scriptAnswer(new AnswerResult(Action.ANSWER, "Ответ",
                List.of(new AnswerSource(UUID.randomUUID(), "пятого рабочего дня")), null, "Stub"));
        provider.scriptEmbeddings(List.of(vector));

        MessageReadDto bot = dialogService.createDialog(OWNER, UUID.randomUUID(), "Вопрос").messages().get(1);

        assertEquals(Action.REFUSE, bot.action());
        assertEquals(RefusalReason.SOURCE_VALIDATION_FAILED, bot.refusalReason());
        assertEquals(List.of(chunk.getDocumentId()), bot.knowledgeDocumentIds());
        assertEquals(0, count("SELECT COUNT(*) FROM support_bot.message_source WHERE message_id = ?", bot.id()));
    }

    @Test
    @DisplayName("Ошибка token count сохраняется как BOT ERROR без вызова генератора")
    void ragTokenCountErrorIsStoredWithoutAnswer() {
        properties.getKnowledge().setEnabled(true);
        provider.scriptClassification(classification(Intent.CONSULTATION, Action.ANSWER,
                ClarificationResult.NOT_APPLICABLE));
        provider.scriptTokenCountError(ProviderErrorCode.PROVIDER_UNAVAILABLE);

        assertThrows(ProviderResponseException.class,
                () -> dialogService.createDialog(OWNER, UUID.randomUUID(), "Вопрос"));

        assertEquals(0, provider.answerCalls());
        assertEquals(1, count("""
                SELECT COUNT(*) FROM support_bot.message
                WHERE author = 'BOT' AND answer_type = 'ERROR' AND error_code = 'PROVIDER_UNAVAILABLE'
                """));
    }

    @Test
    @DisplayName("Admin Knowledge API повторяет checksum, отзывает документ и возвращает плоский список")
    void adminKnowledgeApiSupportsChecksumReplayWithdrawalAndFlatList() throws Exception {
        MockMultipartFile v1 = new MockMultipartFile("file", "instruction.md", "text/markdown",
                MARKDOWN_FOR_API.getBytes(StandardCharsets.UTF_8));

        MvcResult created = mockMvc.perform(multipart("/admin/knowledge/documents")
                        .file(v1).param("title", "Инструкция").with(authentication(bearerToken())))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.requestId").doesNotExist())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.embeddingProvider").value("STUB"))
                .andExpect(jsonPath("$.embeddingDimensions").value(1024))
                .andReturn();
        UUID documentId = UUID.fromString(objectMapper.readTree(created.getResponse().getContentAsByteArray())
                .at("/documentId").asText());
        mockMvc.perform(multipart("/admin/knowledge/documents")
                        .file(v1).param("title", "Инструкция").with(authentication(bearerToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentId").value(documentId.toString()));

        mockMvc.perform(post("/admin/knowledge/documents/{documentId}/withdraw", documentId)
                        .with(authentication(bearerToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WITHDRAWN"))
                .andExpect(jsonPath("$.withdrawnAt").isNotEmpty());
        mockMvc.perform(get("/admin/knowledge/documents").with(authentication(bearerToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents[0].documentId").value(documentId.toString()))
                .andExpect(jsonPath("$.documents[0].status").value("WITHDRAWN"))
                .andExpect(jsonPath("$.documents[0].versions").doesNotExist());
    }

    @Test
    @DisplayName("Chunk API читает ACTIVE и WITHDRAWN, скрывает FAILED и требует Bearer")
    void chunkApiUsesAuthorizationAndDocumentStatus() throws Exception {
        var document = knowledgeService.createDocument(OWNER, "Учебная инструкция", file(MARKDOWN_FOR_API));
        KnowledgeChunk oldChunk = chunks.findByDocumentIdOrderByChunkIndex(document.documentId()).getFirst();

        mockMvc.perform(get("/knowledge/chunks/{chunkId}", oldChunk.getId()).with(authentication(bearerToken())))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.chunkId").value(oldChunk.getId().toString()))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.sectionTitle").value("Отчёты"));

        knowledgeService.withdrawDocument(document.documentId());
        KnowledgeChunkReadDto withdrawn = knowledgeService.readChunk(oldChunk.getId());
        assertEquals(KnowledgeDocumentStatus.WITHDRAWN, withdrawn.status());

        provider.scriptEmbeddingError(ProviderErrorCode.PROVIDER_UNAVAILABLE);
        assertThrows(ProviderException.class, () -> knowledgeService.createDocument(OWNER, "Новая инструкция",
                file("# Отчёты\n\nТретья редакция.")));
        var failedDocument = knowledgeDocuments.findAll().stream()
                .filter(candidate -> candidate.getStatus() == KnowledgeDocumentStatus.FAILED).findFirst().orElseThrow();
        KnowledgeChunk failedChunk = chunks.findByDocumentIdOrderByChunkIndex(failedDocument.getId()).getFirst();
        KnowledgeOperationException hidden = assertThrows(KnowledgeOperationException.class,
                () -> knowledgeService.readChunk(failedChunk.getId()));
        assertEquals("KNOWLEDGE_CHUNK_NOT_FOUND", hidden.code().name());
        mockMvc.perform(get("/knowledge/chunks/{chunkId}", failedChunk.getId()).with(authentication(bearerToken())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("KNOWLEDGE_CHUNK_NOT_FOUND"));
        mockMvc.perform(get("/knowledge/chunks/{chunkId}", oldChunk.getId()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Knowledge API возвращает 400/404/409 с безопасными кодами и 401 без Bearer")
    void knowledgeApiMapsValidationNotFoundConflictAndUnauthorized() throws Exception {
        mockMvc.perform(multipart("/admin/knowledge/documents")
                        .file(new MockMultipartFile("file", "instruction.md", "text/markdown",
                                MARKDOWN_FOR_API.getBytes(StandardCharsets.UTF_8)))
                        .with(authentication(bearerToken())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mockMvc.perform(multipart("/admin/knowledge/documents")
                        .file(new MockMultipartFile("file", "instruction.txt", "text/plain", new byte[]{1}))
                        .param("requestId", UUID.randomUUID().toString()).param("title", "Инструкция")
                        .with(authentication(bearerToken())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mockMvc.perform(post("/admin/knowledge/documents/{documentId}/withdraw", UUID.randomUUID())
                        .with(authentication(bearerToken())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("KNOWLEDGE_DOCUMENT_NOT_FOUND"));

        knowledgeService.createDocument(OWNER, "Инструкция", file(MARKDOWN_FOR_API));
        mockMvc.perform(multipart("/admin/knowledge/documents")
                        .file(new MockMultipartFile("file", "instruction.md", "text/markdown",
                                MARKDOWN_FOR_API.getBytes(StandardCharsets.UTF_8)))
                        .param("title", "Другая").with(authentication(bearerToken())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("KNOWLEDGE_CONTENT_CONFLICT"));
        mockMvc.perform(get("/admin/knowledge/documents"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("OpenAPI содержит Knowledge paths и схему источников без Admin-подтверждений заявок")
    void openApiContainsKnowledgePathsAndMessageSources() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/admin/knowledge/documents'].post").exists())
                .andExpect(jsonPath("$.paths['/admin/knowledge/documents/{documentId}/withdraw'].post").exists())
                .andExpect(jsonPath("$.paths['/admin/knowledge/documents/{documentId}/versions']").doesNotExist())
                .andExpect(jsonPath("$.paths['/knowledge/chunks/{chunkId}'].get").exists())
                .andExpect(jsonPath("$.components.schemas.MessageSourceReadDto.properties.chunkId").exists())
                .andExpect(jsonPath("$.components.schemas.MessageSourceReadDto.properties.quote").exists());
    }

    private MockMultipartFile file(String markdown) {
        return new MockMultipartFile("file", "instruction.md", "text/markdown",
                markdown.getBytes(StandardCharsets.UTF_8));
    }

    private KnowledgeChunk createKnowledge(float[] documentVector) {
        provider.scriptEmbeddings(List.of(documentVector));
        var document = knowledgeService.createDocument(OWNER, "Учебная инструкция",
                new MockMultipartFile("file", "instruction.md", "text/markdown",
                        "# Отчёты\n\nЗаполните отчёт до пятого рабочего дня."
                                .getBytes(StandardCharsets.UTF_8)));
        return chunks.findByDocumentIdOrderByChunkIndex(document.documentId()).getFirst();
    }

    private float[] vector(float first, float second) {
        float[] vector = new float[1024];
        vector[0] = first;
        vector[1] = second;
        return vector;
    }

    private void assertFailedActionBypassesGenerator(Intent intent, Action proposedAction, int previousFailures) {
        UUID dialogId = awaitingDialog(previousFailures);
        String text = "Ответ без запрошенного значения";
        provider.scriptClassification(proposedAction == Action.ANSWER
                ? new ClassificationResult(intent, new BigDecimal("0.91"), proposedAction, null, null,
                ClarificationResult.FAILED, null, "Stub")
                : classification(intent, proposedAction, ClarificationResult.FAILED));
        MessagePairReadDto result = dialogService.sendMessage(OWNER, dialogId, text);
        MessageReadDto bot = result.messages().get(1);
        boolean escalation = previousFailures == 2;

        assertEquals(escalation ? Action.OFFER_ESCALATION : Action.ASK_CLARIFICATION, bot.action());
        assertEquals(escalation
                ? "Похоже, нужно оформить обращение специалисту. Подтвердите создание черновика текстовым сообщением. "
                + "После согласия переписка будет закрыта, но черновик останется доступным для редактирования и отправки на рассмотрение."
                : "Уточните, пожалуйста, что именно вы хотите узнать об ИСУП?", bot.text());
        assertNull(bot.refusalReason());
        assertEquals(List.of(), bot.sources());
        assertEquals(List.of(), bot.knowledgeDocumentIds());
        assertEquals(escalation ? 0 : previousFailures + 1, scenario(dialogId, "clarification_failures"));
        assertEquals(0, provider.answerCalls());
        assertEquals(0, provider.answerCalls());
    }

    private UUID awaitingDialog(int previousFailures) {
        provider.scriptClassification(classification(Intent.CONSULTATION, Action.ASK_CLARIFICATION,
                ClarificationResult.NOT_APPLICABLE));
        UUID dialogId = dialogService.createDialog(OWNER, UUID.randomUUID(), "Исходный неясный вопрос")
                .dialog().dialogId();
        for (int index = 0; index < previousFailures; index++) {
            provider.scriptClassification(classification(Intent.CONSULTATION, Action.ASK_CLARIFICATION,
                    ClarificationResult.FAILED));
            dialogService.sendMessage(OWNER, dialogId, "Нет запрошенного значения");
        }
        return dialogId;
    }

    private ClassificationResult classification(Intent intent, Action action, ClarificationResult clarificationResult) {
        return new ClassificationResult(intent, new BigDecimal("0.91"), action,
                action == Action.ANSWER ? "ежемесячный отчёт" : null,
                action == Action.ASK_CLARIFICATION ? "Что именно нужно уточнить?" : null,
                clarificationResult, action == Action.REFUSE ? RefusalReason.OUT_OF_SCOPE : null, "Stub");
    }

    private int scenarioAfterSend(UUID dialogId) {
        MessagePairReadDto result = dialogService.sendMessage(OWNER, dialogId, "Нет данных");
        assertEquals(Action.ASK_CLARIFICATION, result.messages().get(1).action());
        return scenario(dialogId, "clarification_failures");
    }

    private int scenario(UUID dialogId, String column) {
        return jdbcTemplate.queryForObject("SELECT " + column + " FROM support_bot.dialog WHERE id = ?",
                Integer.class, dialogId);
    }

    private String scenarioName(UUID dialogId) {
        return jdbcTemplate.queryForObject("SELECT scenario_intent FROM support_bot.dialog WHERE id = ?",
                String.class, dialogId);
    }

    private int count(String sql, Object... args) {
        Integer result = jdbcTemplate.queryForObject(sql, Integer.class, args);
        return result == null ? 0 : result;
    }

    private org.springframework.test.web.servlet.ResultActions postCreate(UUID requestId, String text) throws Exception {
        return mockMvc.perform(post("/dialogs").with(authentication(bearerToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new TestRequest(requestId, text))));
    }

    private AbstractAuthenticationToken bearerToken() {
        Jwt jwt = Jwt.withTokenValue("test-token").header("alg", "none").subject(OWNER)
                .claim("client_id", "support-bot-test").build();
        return new JwtBearerTokenAuthenticationConverter().convert(jwt);
    }

    private record TestRequest(UUID requestId, String text) {
    }
}
