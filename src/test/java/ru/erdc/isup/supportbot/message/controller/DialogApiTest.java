package ru.erdc.isup.supportbot.message.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.erdc.isup.supportbot.AbstractIntegrationTest;
import ru.erdc.isup.supportbot.ai.provider.ScriptedAiProvider;
import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;
import ru.erdc.isup.supportbot.common.exception.DialogClosedException;
import ru.erdc.isup.supportbot.common.exception.DialogOperationException;
import ru.erdc.isup.supportbot.common.exception.RequestIdConflictException;
import ru.erdc.isup.supportbot.message.dto.DialogReadDto;
import ru.erdc.isup.supportbot.message.dto.MessagePairReadDto;
import ru.erdc.isup.supportbot.message.service.DialogService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@DisplayName("Интеграционный тест API независимых диалогов")
class DialogApiTest extends AbstractIntegrationTest {
    private static final String OWNER_A = "10000000-0000-4000-8000-000000000001";
    private static final String OWNER_B = "10000000-0000-4000-8000-000000000002";
    private static final String MISSING_DIALOG = "99999999-0000-4000-8000-000000000001";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private DialogService dialogService;
    @Autowired private ScriptedAiProvider stubAiProvider;

    @AfterEach
    void resetProvider() {
        stubAiProvider.reset();
    }

    @Test
    void givenNewOwner_whenListAndReadMissing_thenEmptyListAndNotFound() throws Exception {
        mockMvc.perform(get("/dialogs").with(authentication(bearerToken(OWNER_A))))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(content().json("{\"dialogs\":[]}", true));
        assertNotFoundLikeMissing(get("/dialogs/{id}", MISSING_DIALOG));
        assertEquals(0, count("SELECT COUNT(*) FROM support_bot.dialog WHERE owner_keycloak_id = ?", OWNER_A));
    }

    @Test
    void givenTwoFirstMessages_whenCreate_thenTwoIndependentActiveDialogs() throws Exception {
        JsonNode first = createDialog(OWNER_A, UUID.randomUUID(), "  Как заполнить отчёт?  ");
        JsonNode second = createDialog(OWNER_A, UUID.randomUUID(), "Как получить доступ?");

        assertCreatedPair(first, "Как заполнить отчёт?");
        assertCreatedPair(second, "Как получить доступ?");
        UUID firstDialog = uuid(first.at("/dialog/dialogId"));
        UUID secondDialog = uuid(second.at("/dialog/dialogId"));
        assertNotEquals(firstDialog, secondDialog);
        assertEquals(2, readDialog(OWNER_A, firstDialog).get("messages").size());
        assertEquals(2, readDialog(OWNER_A, secondDialog).get("messages").size());
        mockMvc.perform(get("/dialogs").with(authentication(bearerToken(OWNER_A))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dialogs.length()").value(2))
                .andExpect(jsonPath("$.dialogs[0].dialogId").value(secondDialog.toString()))
                .andExpect(jsonPath("$.dialogs[1].dialogId").value(firstDialog.toString()));
    }

    @Test
    void givenCompletedPair_whenRepeatSameText_thenNewCompletedPairIsCreated() throws Exception {
        UUID dialogId = uuid(createDialog(OWNER_A, UUID.randomUUID(), "Первая тема").at("/dialog/dialogId"));

        JsonNode first = sendMessage(OWNER_A, dialogId, "Уточнение");
        JsonNode repeated = sendMessage(OWNER_A, dialogId, "  Уточнение  ");

        assertNotEquals(first.at("/messages/0/id").asText(), repeated.at("/messages/0/id").asText());
        assertEquals(6, readDialog(OWNER_A, dialogId).get("messages").size());
        assertTrue(repeated.at("/requestId").isMissingNode());
        assertTrue(repeated.at("/messages/0/requestId").isMissingNode());
        assertTrue(repeated.at("/messages/1/test").isMissingNode());
    }

    @Test
    void givenCreationRequest_whenRepeatConflictAndClose_thenStablePairAndNoDuplicates() throws Exception {
        UUID requestId = UUID.randomUUID();
        JsonNode original = createDialog(OWNER_A, requestId, "Первый вопрос");
        UUID dialogId = uuid(original.at("/dialog/dialogId"));
        String originalActivity = original.at("/dialog/lastActivityAt").asText();

        JsonNode repeated = createDialog(OWNER_A, requestId, "  Первый вопрос  ");
        assertEquals(original.at("/messages"), repeated.at("/messages"));
        assertEquals(originalActivity, repeated.at("/dialog/lastActivityAt").asText());
        assertEquals(1, count("SELECT COUNT(*) FROM support_bot.dialog WHERE owner_keycloak_id = ?", OWNER_A));
        assertEquals(2, count("SELECT COUNT(*) FROM support_bot.message WHERE dialog_id = ?", dialogId));

        postJson("/dialogs", creationBody(requestId, "Другой текст"), OWNER_A)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REQUEST_ID_CONFLICT"));

        closeDialog(OWNER_A, dialogId);
        JsonNode afterCloseRepeat = createDialog(OWNER_A, requestId, "Первый вопрос");
        assertEquals(original.at("/messages"), afterCloseRepeat.at("/messages"));
        assertEquals("CLOSED", afterCloseRepeat.at("/dialog/status").asText());
    }

    @Test
    void givenClosedDialog_whenSend_thenConflictWithoutNewMessages() throws Exception {
        JsonNode created = createDialog(OWNER_A, UUID.randomUUID(), "Тема");
        UUID dialogId = uuid(created.at("/dialog/dialogId"));
        sendMessage(OWNER_A, dialogId, "До закрытия");
        JsonNode closed = closeDialog(OWNER_A, dialogId);

        assertEquals("CLOSED", closed.at("/status").asText());
        assertEquals(closed.at("/closedAt").asText(), closeDialog(OWNER_A, dialogId).at("/closedAt").asText());
        postJson("/dialogs/{id}/messages", messageBody("После закрытия"), OWNER_A, dialogId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DIALOG_CLOSED"));
        assertEquals(4, readDialog(OWNER_A, dialogId).get("messages").size());
    }

    @Test
    void givenOtherOwner_whenReadSendAndClose_thenSameNotFoundWithoutChanges() throws Exception {
        UUID creationRequest = UUID.randomUUID();
        UUID dialogId = uuid(createDialog(OWNER_A, creationRequest, "Личная тема").at("/dialog/dialogId"));

        assertNotFoundLikeMissing(get("/dialogs/{id}", dialogId));
        assertNotFoundLikeMissing(requestJson("/dialogs/{id}/messages", messageBody("Чужой текст"), OWNER_B, dialogId));
        mockMvc.perform(post("/dialogs/{id}/close", dialogId).with(authentication(bearerToken(OWNER_B))))
                .andExpect(status().isNotFound());
        assertEquals(2, count("SELECT COUNT(*) FROM support_bot.message WHERE dialog_id = ?", dialogId));
        JsonNode ownerBDialog = createDialog(OWNER_B, creationRequest, "Личная тема");
        assertNotEquals(dialogId, uuid(ownerBDialog.at("/dialog/dialogId")));
    }

    @Test
    void givenInvalidRequestsAndSecurityContexts_whenCall_thenValidationOrUnauthorized() throws Exception {
        postJson("/dialogs", creationBody(UUID.randomUUID(), "   "), OWNER_A).andExpect(status().isBadRequest());
        postJson("/dialogs", creationBody(UUID.randomUUID(), "x".repeat(4001)), OWNER_A).andExpect(status().isBadRequest());
        postJson("/dialogs", "{\"requestId\":\"bad\",\"text\":\"Текст\"}", OWNER_A).andExpect(status().isBadRequest());
        postJson("/dialogs", "{\"text\":\"Текст\"}", OWNER_A).andExpect(status().isBadRequest());
        postJson("/dialogs", "{", OWNER_A).andExpect(status().isBadRequest());
        UUID dialogId = uuid(createDialog(OWNER_A, UUID.randomUUID(), "Тема").at("/dialog/dialogId"));
        postJson("/dialogs/{id}/messages", "{}", OWNER_A, dialogId).andExpect(status().isBadRequest());
        mockMvc.perform(get("/dialogs")).andExpect(status().isUnauthorized()).andExpect(content().string(""));
        mockMvc.perform(get("/dialogs").header("system", "test-system-token"))
                .andExpect(status().isUnauthorized()).andExpect(content().string(""));
    }

    @Test
    void givenMigratedApplication_whenInspectSchemaAndDocs_thenSimplifiedContractExists() throws Exception {
        assertEquals(0, count("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = 'support_bot'
                  AND ((table_name = 'dialog' AND column_name LIKE 'processing_%')
                    OR (table_name = 'message' AND column_name IN ('client_request_id', 'simulated')))
                """));
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/dialogs'].post").exists())
                .andExpect(jsonPath("$.paths['/dialogs/{dialogId}/messages'].post").exists())
                .andExpect(jsonPath("$.components.schemas.MessageCreateDto.properties.requestId").doesNotExist())
                .andExpect(jsonPath("$.components.schemas.MessageReadDto.properties.requestId").doesNotExist())
                .andExpect(jsonPath("$.components.schemas.MessageReadDto.properties.test").doesNotExist())
                .andExpect(jsonPath("$.components.schemas.AnswerType.enum[?(@ == 'TEST')]").doesNotExist());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void givenConcurrentCreation_whenProviderIsOutsideTransaction_thenSameDialogIsBusy() throws Exception {
        String owner = UUID.randomUUID().toString();
        UUID requestId = UUID.randomUUID();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            stubAiProvider.blockClassification(entered, release);
            Future<MessagePairReadDto> first = executor.submit(() -> dialogService.createDialog(owner, requestId, "Тема"));
            assertTrue(entered.await(10, TimeUnit.SECONDS));
            DialogOperationException repeated = assertThrows(DialogOperationException.class,
                    () -> dialogService.createDialog(owner, requestId, "Тема"));
            assertEquals("DIALOG_BUSY", repeated.code().name());
            UUID dialogId = findDialogId(owner, requestId);
            DialogOperationException close = assertThrows(DialogOperationException.class,
                    () -> dialogService.closeDialog(owner, dialogId));
            assertEquals("DIALOG_BUSY", close.code().name());
            release.countDown();
            MessagePairReadDto original = first.get(20, TimeUnit.SECONDS);
            assertEquals(original.messages(), dialogService.createDialog(owner, requestId, "Тема").messages());
            assertEquals(2, count("SELECT COUNT(*) FROM support_bot.message WHERE dialog_id = ?", dialogId));
        } finally {
            release.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
            deleteOwner(owner);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void givenConcurrentCreationWithDifferentText_whenRace_thenTitleAndFirstPairHaveSameWinner() throws Exception {
        String owner = UUID.randomUUID().toString();
        UUID requestId = UUID.randomUUID();
        try {
            List<Object> outcomes = runConcurrently(
                    () -> createAllowConflict(owner, requestId, "Первый текст"),
                    () -> createAllowConflict(owner, requestId, "Второй текст"));

            List<MessagePairReadDto> successes = outcomes.stream().filter(MessagePairReadDto.class::isInstance)
                    .map(MessagePairReadDto.class::cast).toList();
            assertEquals(1, successes.size());
            MessagePairReadDto winner = successes.getFirst();
            assertEquals(winner.dialog().title(), winner.messages().getFirst().text());
            assertEquals(1, outcomes.stream().filter(outcome -> outcome instanceof DialogOperationException
                    || outcome instanceof RequestIdConflictException).count());
            String losingText = winner.messages().getFirst().text().equals("Первый текст")
                    ? "Второй текст" : "Первый текст";
            assertThrows(RequestIdConflictException.class,
                    () -> dialogService.createDialog(owner, requestId, losingText));
            assertEquals(2, count("SELECT COUNT(*) FROM support_bot.message WHERE dialog_id = ?",
                    winner.dialog().dialogId()));
        } finally {
            deleteOwner(owner);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void givenConcurrentMessages_whenProviderIsOutsideTransaction_thenSecondGetsBusyAndFinallyReleases() throws Exception {
        String owner = UUID.randomUUID().toString();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            UUID dialogId = dialogService.createDialog(owner, UUID.randomUUID(), "Тема").dialog().dialogId();
            stubAiProvider.blockClassification(entered, release);
            Future<MessagePairReadDto> first = executor.submit(() -> dialogService.sendMessage(owner, dialogId, "Первый"));
            assertTrue(entered.await(10, TimeUnit.SECONDS));
            DialogOperationException busy = assertThrows(DialogOperationException.class,
                    () -> dialogService.sendMessage(owner, dialogId, "Второй"));
            assertEquals("DIALOG_BUSY", busy.code().name());
            release.countDown();
            first.get(20, TimeUnit.SECONDS);
            dialogService.sendMessage(owner, dialogId, "После освобождения");
            assertEquals(6, count("SELECT COUNT(*) FROM support_bot.message WHERE dialog_id = ?", dialogId));
            assertEquals(0, count("""
                    SELECT COUNT(*) FROM support_bot.message u
                    LEFT JOIN support_bot.message b ON b.answer_to_id = u.id AND b.dialog_id = u.dialog_id
                    WHERE u.dialog_id = ? AND u.author = 'USER' AND b.id IS NULL
                    """, dialogId));
        } finally {
            release.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
            deleteOwner(owner);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void givenUnexpectedProviderFailure_whenRetry_thenRegistryIsReleasedWithoutIncompleteUser() {
        String owner = UUID.randomUUID().toString();
        try {
            UUID dialogId = dialogService.createDialog(owner, UUID.randomUUID(), "Тема").dialog().dialogId();
            stubAiProvider.scriptClassificationFailure(new IllegalStateException("Сбой теста"));
            assertThrows(IllegalStateException.class, () -> dialogService.sendMessage(owner, dialogId, "Сбой"));
            assertEquals(2, count("SELECT COUNT(*) FROM support_bot.message WHERE dialog_id = ?", dialogId));

            dialogService.sendMessage(owner, dialogId, "После сбоя");
            assertEquals(4, count("SELECT COUNT(*) FROM support_bot.message WHERE dialog_id = ?", dialogId));
        } finally {
            deleteOwner(owner);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void givenDifferentDialogs_whenOneProviderCallIsBlocked_thenOtherDialogContinues() throws Exception {
        String owner = UUID.randomUUID().toString();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            UUID first = dialogService.createDialog(owner, UUID.randomUUID(), "Первая").dialog().dialogId();
            UUID second = dialogService.createDialog(owner, UUID.randomUUID(), "Вторая").dialog().dialogId();
            stubAiProvider.blockClassification(entered, release);
            Future<MessagePairReadDto> blocked = executor.submit(() -> dialogService.sendMessage(owner, first, "Ждёт"));
            assertTrue(entered.await(10, TimeUnit.SECONDS));
            dialogService.sendMessage(owner, second, "Независимый");
            release.countDown();
            blocked.get(20, TimeUnit.SECONDS);
            assertEquals(4, count("SELECT COUNT(*) FROM support_bot.message WHERE dialog_id = ?", second));
        } finally {
            release.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
            deleteOwner(owner);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void givenConcurrentSendAndClose_whenRace_thenOnlyAtomicOutcomes() throws Exception {
        String owner = UUID.randomUUID().toString();
        try {
            UUID dialogId = dialogService.createDialog(owner, UUID.randomUUID(), "Тема").dialog().dialogId();
            List<Object> results = runConcurrently(
                    () -> {
                        try {
                            return dialogService.sendMessage(owner, dialogId, "Гонка");
                        } catch (DialogClosedException | DialogOperationException exception) {
                            return exception;
                        }
                    },
                    () -> {
                        try {
                            return dialogService.closeDialog(owner, dialogId);
                        } catch (DialogOperationException exception) {
                            return exception;
                        }
                    });
            if (results.get(0) instanceof MessagePairReadDto) {
                assertInstanceOf(DialogOperationException.class, results.get(1));
                dialogService.closeDialog(owner, dialogId);
                assertEquals(4, count("SELECT COUNT(*) FROM support_bot.message WHERE dialog_id = ?", dialogId));
            } else {
                assertInstanceOf(DialogReadDto.class, results.get(1));
                assertEquals(2, count("SELECT COUNT(*) FROM support_bot.message WHERE dialog_id = ?", dialogId));
            }
            assertEquals("CLOSED", dialogService.readDialog(owner, dialogId).dialog().status().name());
        } finally {
            deleteOwner(owner);
        }
    }

    @Test
    void givenEqualTimestampsAndSmallerBotIds_whenRead_thenUserPairsRemainAdjacent() throws Exception {
        String owner = UUID.randomUUID().toString();
        UUID dialogId = UUID.randomUUID();
        UUID firstUser = UUID.fromString("f0000000-0000-4000-8000-000000000001");
        UUID firstBot = UUID.fromString("00000000-0000-4000-8000-000000000001");
        UUID secondUser = UUID.fromString("f0000000-0000-4000-8000-000000000002");
        UUID secondBot = UUID.fromString("00000000-0000-4000-8000-000000000002");
        Instant timestamp = Instant.parse("2026-12-15T10:15:30.100Z");
        insertDialog(dialogId, owner, timestamp);
        insertUser(firstUser, dialogId, "Первый", timestamp);
        insertUser(secondUser, dialogId, "Второй", timestamp);
        insertBot(firstBot, dialogId, firstUser, timestamp);
        insertBot(secondBot, dialogId, secondUser, timestamp);

        JsonNode details = readDialog(owner, dialogId);
        assertEquals(firstUser.toString(), details.at("/messages/0/id").asText());
        assertEquals(firstBot.toString(), details.at("/messages/1/id").asText());
        assertEquals(secondUser.toString(), details.at("/messages/2/id").asText());
        assertEquals(secondBot.toString(), details.at("/messages/3/id").asText());
    }

    @Test
    void givenMixedHistory_whenSend_thenOnlySixCompletedNonErrorPairsReachProvider() {
        UUID dialogId = UUID.randomUUID();
        Instant started = Instant.now().minus(Duration.ofSeconds(1000));
        insertDialog(dialogId, OWNER_A, started);
        for (int index = 0; index < 7; index++) {
            insertHistoryPair(dialogId, "pair-" + index, "answer-" + index, false, started.plusSeconds(index));
        }
        insertHistoryPair(dialogId, "error", "error-answer", true, started.plusSeconds(7));

        dialogService.sendMessage(OWNER_A, dialogId, "Новый вопрос");

        var history = stubAiProvider.lastClassificationRequest().context().history();
        assertEquals(6, history.size());
        for (int index = 0; index < 6; index++) {
            assertEquals("pair-" + (index + 1), history.get(index).userText());
            assertEquals("answer-" + (index + 1), history.get(index).botText());
        }
    }

    private JsonNode createDialog(String owner, UUID requestId, String text) throws Exception {
        MvcResult result = postJson("/dialogs", creationBody(requestId, text), owner)
                .andExpect(status().isOk()).andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store")).andReturn();
        return json(result);
    }

    private JsonNode sendMessage(String owner, UUID dialogId, String text) throws Exception {
        MvcResult result = postJson("/dialogs/{id}/messages", messageBody(text), owner, dialogId)
                .andExpect(status().isOk()).andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store")).andReturn();
        return json(result);
    }

    private JsonNode readDialog(String owner, UUID dialogId) throws Exception {
        MvcResult result = mockMvc.perform(get("/dialogs/{id}", dialogId).with(authentication(bearerToken(owner))))
                .andExpect(status().isOk()).andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store")).andReturn();
        return json(result);
    }

    private JsonNode closeDialog(String owner, UUID dialogId) throws Exception {
        MvcResult result = mockMvc.perform(post("/dialogs/{id}/close", dialogId).with(authentication(bearerToken(owner))))
                .andExpect(status().isOk()).andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store")).andReturn();
        return json(result);
    }

    private ResultActions postJson(String path, String json, String owner, Object... pathVariables) throws Exception {
        return mockMvc.perform(requestJson(path, json, owner, pathVariables));
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder requestJson(
            String path, String json, String owner, Object... pathVariables) {
        return post(path, pathVariables).with(authentication(bearerToken(owner)))
                .contentType(MediaType.APPLICATION_JSON).content(json);
    }

    private Object createAllowConflict(String owner, UUID requestId, String text) {
        try {
            return dialogService.createDialog(owner, requestId, text);
        } catch (DialogOperationException | RequestIdConflictException exception) {
            return exception;
        }
    }

    private <T> List<T> runConcurrently(Callable<T> first, Callable<T> second) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<T> firstFuture = executor.submit(() -> { ready.countDown(); start.await(); return first.call(); });
            Future<T> secondFuture = executor.submit(() -> { ready.countDown(); start.await(); return second.call(); });
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            return List.of(firstFuture.get(20, TimeUnit.SECONDS), secondFuture.get(20, TimeUnit.SECONDS));
        } finally {
            start.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    private void insertDialog(UUID dialogId, String owner, Instant started) {
        jdbcTemplate.update("""
                INSERT INTO support_bot.dialog (
                    id, owner_keycloak_id, creation_request_id, title, status, started_at, last_activity_at,
                    created_at, updated_at
                ) VALUES (?, ?, ?, 'История', 'ACTIVE', ?, ?, ?, ?)
                """, dialogId, owner, UUID.randomUUID(), Timestamp.from(started), Timestamp.from(started),
                Timestamp.from(started), Timestamp.from(started));
    }

    private void insertHistoryPair(UUID dialogId, String userText, String botText, boolean error, Instant createdAt) {
        UUID userId = UUID.randomUUID();
        insertUser(userId, dialogId, userText, createdAt);
        jdbcTemplate.update("""
                INSERT INTO support_bot.message (
                    id, dialog_id, author, text, answer_to_id, answer_type, created_at, updated_at, error_code,
                    intent, confidence, action, chat_model, prompt_bundle_version, prompt_bundle_checksum,
                    knowledge_document_ids
                ) VALUES (?, ?, 'BOT', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)
                """, UUID.randomUUID(), dialogId, botText, userId, error ? "ERROR" : "AI",
                Timestamp.from(createdAt), Timestamp.from(createdAt), error ? "PROVIDER_UNAVAILABLE" : null,
                error ? null : "CONSULTATION", error ? null : 1.0, error ? null : "ANSWER",
                error ? null : "Stub", error ? null : "m3-v1", error ? null : "0".repeat(64),
                error ? null : "[]");
    }

    private UUID findDialogId(String owner, UUID creationRequestId) {
        return jdbcTemplate.queryForObject("""
                SELECT id FROM support_bot.dialog WHERE owner_keycloak_id = ? AND creation_request_id = ?
                """, UUID.class, owner, creationRequestId);
    }

    private void deleteOwner(String owner) {
        jdbcTemplate.update("DELETE FROM support_bot.request WHERE dialog_id IN (SELECT id FROM support_bot.dialog WHERE owner_keycloak_id = ?)", owner);
        jdbcTemplate.update("DELETE FROM support_bot.feedback WHERE message_id IN (SELECT id FROM support_bot.message WHERE dialog_id IN (SELECT id FROM support_bot.dialog WHERE owner_keycloak_id = ?))", owner);
        jdbcTemplate.update("DELETE FROM support_bot.message_source WHERE message_id IN (SELECT id FROM support_bot.message WHERE dialog_id IN (SELECT id FROM support_bot.dialog WHERE owner_keycloak_id = ?))", owner);
        jdbcTemplate.update("DELETE FROM support_bot.message WHERE author = 'BOT' AND dialog_id IN (SELECT id FROM support_bot.dialog WHERE owner_keycloak_id = ?)", owner);
        jdbcTemplate.update("DELETE FROM support_bot.message WHERE dialog_id IN (SELECT id FROM support_bot.dialog WHERE owner_keycloak_id = ?)", owner);
        jdbcTemplate.update("DELETE FROM support_bot.dialog WHERE owner_keycloak_id = ?", owner);
    }

    private void insertUser(UUID id, UUID dialogId, String text, Instant createdAt) {
        jdbcTemplate.update("""
                INSERT INTO support_bot.message (
                    id, dialog_id, author, text, answer_to_id, answer_type, created_at, updated_at
                ) VALUES (?, ?, 'USER', ?, NULL, NULL, ?, ?)
                """, id, dialogId, text, Timestamp.from(createdAt), Timestamp.from(createdAt));
    }

    private void insertBot(UUID id, UUID dialogId, UUID answerToId, Instant createdAt) {
        jdbcTemplate.update("""
                INSERT INTO support_bot.message (
                    id, dialog_id, author, text, answer_to_id, answer_type, created_at, updated_at,
                    intent, confidence, action, chat_model, prompt_bundle_version, prompt_bundle_checksum,
                    knowledge_document_ids
                ) VALUES (?, ?, 'BOT', 'Ответ', ?, 'AI', ?, ?, 'CONSULTATION', 1.0, 'ANSWER',
                          'Stub', 'm3-v1', ?, '[]')
                """, id, dialogId, answerToId, Timestamp.from(createdAt), Timestamp.from(createdAt), "0".repeat(64));
    }

    private void assertCreatedPair(JsonNode response, String text) {
        assertEquals("ACTIVE", response.at("/dialog/status").asText());
        assertEquals(text, response.at("/dialog/title").asText());
        assertEquals(2, response.get("messages").size());
        assertEquals("USER", response.at("/messages/0/author").asText());
        assertEquals("BOT", response.at("/messages/1/author").asText());
        assertEquals(text, response.at("/messages/0/text").asText());
        assertEquals(response.at("/messages/0/id").asText(), response.at("/messages/1/answerToId").asText());
        assertTrue(response.at("/requestId").isMissingNode());
        assertTrue(response.at("/messages/0/requestId").isMissingNode());
        assertTrue(response.at("/messages/1/test").isMissingNode());
    }

    private void assertNotFoundLikeMissing(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
            throws Exception {
        String actual = mockMvc.perform(request.with(authentication(bearerToken(OWNER_B))))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        String missing = mockMvc.perform(get("/dialogs/{id}", MISSING_DIALOG).with(authentication(bearerToken(OWNER_B))))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        assertEquals(missing, actual);
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsByteArray());
    }

    private UUID uuid(JsonNode node) {
        return UUID.fromString(node.asText());
    }

    private int count(String sql, Object... arguments) {
        Integer count = jdbcTemplate.queryForObject(sql, Integer.class, arguments);
        return count == null ? 0 : count;
    }

    private String creationBody(UUID requestId, String text) throws Exception {
        return objectMapper.writeValueAsString(new TestCreationRequest(requestId, text));
    }

    private String messageBody(String text) throws Exception {
        return objectMapper.writeValueAsString(new TestMessageRequest(text));
    }

    private AbstractAuthenticationToken bearerToken(String subject) {
        Jwt jwt = Jwt.withTokenValue("test-token").header("alg", "none").subject(subject)
                .claim("client_id", "support-bot-test").build();
        return new JwtBearerTokenAuthenticationConverter().convert(jwt);
    }

    private record TestCreationRequest(UUID requestId, String text) { }
    private record TestMessageRequest(String text) { }
}
