package ru.erdc.isup.supportbot.message.controller;



import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtBearerTokenAuthenticationConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import ru.erdc.isup.supportbot.AbstractIntegrationTest;
import ru.erdc.isup.supportbot.ai.model.record.AnswerResult;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationResult;
import ru.erdc.isup.supportbot.ai.exception.ProviderResponseException;
import ru.erdc.isup.supportbot.ai.provider.ScriptedAiProvider;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.ClarificationResult;
import ru.erdc.isup.supportbot.common.enumeration.Intent;
import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;
import ru.erdc.isup.supportbot.common.exception.DialogClosedException;
import ru.erdc.isup.supportbot.common.exception.RequestOperationException;
import ru.erdc.isup.supportbot.message.dto.FeedbackReadDto;
import ru.erdc.isup.supportbot.message.dto.FeedbackUpdateDto;
import ru.erdc.isup.supportbot.message.dto.MessageReadDto;
import ru.erdc.isup.supportbot.message.service.DialogService;
import ru.erdc.isup.supportbot.message.service.FeedbackService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("Оценка конкретного BOT-ответа")
class FeedbackApiTest extends AbstractIntegrationTest {
    private static final String OWNER = "10000000-0000-4000-8000-0000000000d1";
    private static final String OTHER = "10000000-0000-4000-8000-0000000000d2";

    @Autowired
    private DialogService dialogs;
    @Autowired
    private FeedbackService feedback;
    @Autowired
    private ScriptedAiProvider provider;
    @Autowired
    private SupportBotProperties properties;
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void cleanUp() {
        provider.reset();
        properties.getKnowledge().setEnabled(true);
        jdbc.update("DELETE FROM support_bot.feedback WHERE keycloak_id IN (?, ?)", OWNER, OTHER);
        jdbc.update("DELETE FROM support_bot.request WHERE reporter_keycloak_id = ?", OWNER);
        jdbc.update("DELETE FROM support_bot.message WHERE author = 'BOT' AND dialog_id IN (SELECT id FROM support_bot.dialog WHERE owner_keycloak_id IN (?, ?))", OWNER, OTHER);
        jdbc.update("DELETE FROM support_bot.message WHERE dialog_id IN (SELECT id FROM support_bot.dialog WHERE owner_keycloak_id IN (?, ?))", OWNER, OTHER);
        jdbc.update("DELETE FROM support_bot.dialog WHERE owner_keycloak_id IN (?, ?)", OWNER, OTHER);
    }

    @Test
    @DisplayName("PUT создаёт одну оценку, изменяет её и возвращает собственную оценку в истории")
    void putCreatesUpdatesAndReturnsOwnFeedback() throws Exception {
        UUID botId = createAnswer();
        putFeedback(botId, 1, "   ")
                .andExpect(status().isOk()).andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.rating").value(1))
                .andExpect(jsonPath("$.comment").doesNotExist());
        putFeedback(botId, 5, "Полезный ответ")
                .andExpect(status().isOk()).andExpect(jsonPath("$.rating").value(5))
                .andExpect(jsonPath("$.comment").value("Полезный ответ"));

        mockMvc.perform(get("/dialogs/{id}", dialogId(botId)).with(authentication(bearerToken(OWNER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[0].feedback").doesNotExist())
                .andExpect(jsonPath("$.messages[1].feedback.rating").value(5))
                .andExpect(jsonPath("$.messages[1].feedback.comment").value("Полезный ответ"));
        assertEquals(1, count("SELECT COUNT(*) FROM support_bot.feedback WHERE message_id = ? AND keycloak_id = ?",
                botId, OWNER));
    }

    @Test
    @DisplayName("Точный повтор не меняет timestamps, а CLOSED допускает только существующий exact replay")
    void exactReplayAndClosedRules() {
        UUID botId = createAnswer();
        FeedbackReadDto created = feedback.put(OWNER, botId, new FeedbackUpdateDto(4, "Комментарий"));
        FeedbackReadDto repeated = feedback.put(OWNER, botId, new FeedbackUpdateDto(4, "Комментарий"));
        assertEquals(created, repeated);
        dialogs.closeDialog(OWNER, dialogId(botId));

        FeedbackReadDto closedReplay = feedback.put(OWNER, botId, new FeedbackUpdateDto(4, "Комментарий"));
        assertEquals(created, closedReplay);
        assertThrows(DialogClosedException.class,
                () -> feedback.put(OWNER, botId, new FeedbackUpdateDto(5, "Изменено")));
    }

    @Test
    @DisplayName("Auditing сохраняет createdAt и обновляет updatedAt только при фактическом изменении")
    void auditingTracksFeedbackCreationAndActualUpdate() throws Exception {
        UUID botId = createAnswer();
        FeedbackReadDto created = feedback.put(OWNER, botId, new FeedbackUpdateDto(4, "Комментарий"));
        assertNotNull(created.createdAt());
        assertNotNull(created.updatedAt());
        FeedbackReadDto repeated = feedback.put(OWNER, botId, new FeedbackUpdateDto(4, "Комментарий"));
        assertEquals(created, repeated);

        Thread.sleep(5);
        FeedbackReadDto updated = feedback.put(OWNER, botId, new FeedbackUpdateDto(5, "Изменено"));

        assertEquals(created.createdAt(), updated.createdAt());
        assertTrue(updated.updatedAt().isAfter(created.updatedAt()));
    }

    @Test
    @DisplayName("Два первых параллельных PUT завершаются успешно и оставляют одну оценку")
    void concurrentInitialPutsShareSingleFeedbackRow() throws Exception {
        UUID botId = createAnswer();
        CountDownLatch firstStored = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch secondStarted = new CountDownLatch(1);
        AtomicInteger secondPid = new AtomicInteger();
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<FeedbackReadDto> first = executor.submit(() -> transactions.execute(status -> {
                FeedbackReadDto result = feedback.put(OWNER, botId, new FeedbackUpdateDto(5, "Одновременно"));
                firstStored.countDown();
                await(releaseFirst);
                return result;
            }));
            assertTrue(firstStored.await(3, TimeUnit.SECONDS));
            Future<FeedbackReadDto> second = executor.submit(() -> transactions.execute(status -> {
                secondPid.set(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                secondStarted.countDown();
                return feedback.put(OWNER, botId, new FeedbackUpdateDto(5, "Одновременно"));
            }));
            assertTrue(secondStarted.await(3, TimeUnit.SECONDS));
            awaitDatabaseLockOrCompletion(secondPid.get(), second);
            releaseFirst.countDown();

            assertEquals(first.get(3, TimeUnit.SECONDS), second.get(3, TimeUnit.SECONDS));
            assertEquals(1, count("SELECT COUNT(*) FROM support_bot.feedback WHERE message_id = ? AND keycloak_id = ?",
                    botId, OWNER));
        } finally {
            releaseFirst.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("PUT ждёт незавершённое закрытие диалога и затем отклоняет новую оценку")
    void feedbackSerializesWithDialogClose() throws Exception {
        UUID botId = createAnswer();
        UUID dialogId = dialogId(botId);
        CountDownLatch closeLocked = new CountDownLatch(1);
        CountDownLatch releaseClose = new CountDownLatch(1);
        CountDownLatch feedbackStarted = new CountDownLatch(1);
        AtomicInteger feedbackPid = new AtomicInteger();
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> closing = executor.submit(() -> transactions.execute(status -> {
                dialogs.closeDialog(OWNER, dialogId);
                closeLocked.countDown();
                await(releaseClose);
                return null;
            }));
            assertTrue(closeLocked.await(3, TimeUnit.SECONDS));
            Future<FeedbackReadDto> pending = executor.submit(() -> transactions.execute(status -> {
                feedbackPid.set(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                feedbackStarted.countDown();
                return feedback.put(OWNER, botId, new FeedbackUpdateDto(5, "После закрытия"));
            }));
            assertTrue(feedbackStarted.await(3, TimeUnit.SECONDS));
            awaitDatabaseLockOrCompletion(feedbackPid.get(), pending);
            releaseClose.countDown();
            closing.get(3, TimeUnit.SECONDS);

            ExecutionException closed = assertThrows(ExecutionException.class,
                    () -> pending.get(3, TimeUnit.SECONDS));
            assertTrue(closed.getCause() instanceof DialogClosedException);
            assertEquals(0, count("SELECT COUNT(*) FROM support_bot.feedback WHERE message_id = ?", botId));
        } finally {
            releaseClose.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("Неверные баллы и длинный комментарий получают 400")
    void invalidFeedbackIsRejected() throws Exception {
        UUID botId = createAnswer();
        putFeedback(botId, 0, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        putFeedback(botId, 6, null).andExpect(status().isBadRequest());
        putFeedback(botId, 5, "x".repeat(2001)).andExpect(status().isBadRequest());
        assertEquals(0, count("SELECT COUNT(*) FROM support_bot.feedback WHERE message_id = ?", botId));
    }

    @Test
    @DisplayName("USER, ERROR, ASK и DRAFT нельзя оценить")
    void unsupportedMessagesAreRejected() {
        UUID dialogId = createAnswerDialog();
        UUID userId = dialogs.readDialog(OWNER, dialogId).messages().get(0).id();
        assertNotAllowed(userId);
        UUID askDialog = createAskDialog();
        assertNotAllowed(dialogs.readDialog(OWNER, askDialog).messages().get(1).id());
        UUID draftDialog = createDraftDialog();
        assertNotAllowed(dialogs.readDialog(OWNER, draftDialog).messages().get(1).id());
        UUID errorDialog = createErrorDialog();
        assertNotAllowed(dialogs.readDialog(OWNER, errorDialog).messages().get(1).id());
    }

    @Test
    @DisplayName("Чужая/несуществующая реплика даёт 404, anonymous 401, OpenAPI содержит PUT")
    void ownershipSecurityAndOpenApi() throws Exception {
        UUID botId = createAnswer();
        RequestOperationException foreign = assertThrows(RequestOperationException.class,
                () -> feedback.put(OTHER, botId, new FeedbackUpdateDto(5, null)));
        assertEquals("FEEDBACK_NOT_FOUND", foreign.code().name());
        RequestOperationException missing = assertThrows(RequestOperationException.class,
                () -> feedback.put(OWNER, UUID.randomUUID(), new FeedbackUpdateDto(5, null)));
        assertEquals("FEEDBACK_NOT_FOUND", missing.code().name());
        mockMvc.perform(put("/messages/{id}/feedback", botId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":5}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/v3/api-docs").with(authentication(bearerToken(OWNER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/messages/{messageId}/feedback'].put").exists())
                .andExpect(jsonPath("$.components.schemas.FeedbackUpdateDto.properties.rating.minimum").value(1))
                .andExpect(jsonPath("$.components.schemas.FeedbackUpdateDto.properties.rating.maximum").value(5));
    }

    private org.springframework.test.web.servlet.ResultActions putFeedback(UUID messageId, int rating, String comment)
            throws Exception {
        return mockMvc.perform(put("/messages/{id}/feedback", messageId)
                .with(authentication(bearerToken(OWNER))).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsBytes(new FeedbackUpdateDto(rating, comment))));
    }

    private void assertNotAllowed(UUID messageId) {
        RequestOperationException error = assertThrows(RequestOperationException.class,
                () -> feedback.put(OWNER, messageId, new FeedbackUpdateDto(5, null)));
        assertEquals("FEEDBACK_NOT_ALLOWED", error.code().name());
    }

    private UUID createAnswer() {
        return createAnswerDialogMessages().get(1).id();
    }

    private UUID createAnswerDialog() {
        return dialogId(createAnswerDialogMessages().get(0).id());
    }

    private List<ru.erdc.isup.supportbot.message.dto.MessageReadDto> createAnswerDialogMessages() {
        properties.getKnowledge().setEnabled(false);
        provider.scriptClassification(new ClassificationResult(Intent.CONSULTATION, BigDecimal.ONE, Action.ANSWER,
                "вопрос", null, ClarificationResult.NOT_APPLICABLE, null, "Stub"));
        provider.scriptAnswer(new AnswerResult(Action.ANSWER, "Ответ", List.of(), null, "Stub"));
        var pair = dialogs.createDialog(OWNER, UUID.randomUUID(), "Вопрос");
        return dialogs.readDialog(OWNER, pair.dialog().dialogId()).messages();
    }

    private UUID createAskDialog() {
        provider.scriptClassification(new ClassificationResult(Intent.CONSULTATION, BigDecimal.ONE,
                Action.ASK_CLARIFICATION, null, "Уточните", ClarificationResult.NOT_APPLICABLE, null, "Stub"));
        return dialogs.createDialog(OWNER, UUID.randomUUID(), "Неясно").dialog().dialogId();
    }

    private UUID createDraftDialog() {
        provider.scriptClassification(new ClassificationResult(Intent.BUG_REPORT, BigDecimal.ONE,
                Action.DRAFT_BUG_REPORT, null, null, ClarificationResult.NOT_APPLICABLE, null, "Stub"));
        return dialogs.createDialog(OWNER, UUID.randomUUID(), "Дефект").dialog().dialogId();
    }

    private UUID createErrorDialog() {
        provider.scriptClassificationError(ProviderErrorCode.PROVIDER_UNAVAILABLE);
        var pair = assertThrows(ProviderResponseException.class,
                () -> dialogs.createDialog(OWNER, UUID.randomUUID(), "Ошибка провайдера"));
        return pair.dialogId();
    }

    private UUID dialogId(UUID messageId) {
        return jdbc.queryForObject("SELECT dialog_id FROM support_bot.message WHERE id = ?", UUID.class, messageId);
    }

    private void awaitDatabaseLockOrCompletion(int pid, Future<?> operation) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (System.nanoTime() < deadline) {
            if (operation.isDone() || count("SELECT COUNT(*) FROM pg_stat_activity "
                    + "WHERE pid = ? AND wait_event_type = 'Lock'", pid) > 0) {
                return;
            }
            Thread.sleep(10);
        }
        throw new AssertionError("Второй поток не начал операцию и не ожидает блокировку БД");
    }

    private void await(CountDownLatch latch) {
        try {
            if (!latch.await(3, TimeUnit.SECONDS)) {
                throw new AssertionError("Транзакция не завершилась за 3 секунды");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError(exception);
        }
    }

    private int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }

    private AbstractAuthenticationToken bearerToken(String owner) {
        Jwt jwt = Jwt.withTokenValue("test").header("alg", "none").subject(owner).build();
        return new JwtBearerTokenAuthenticationConverter().convert(jwt);
    }
}
