package ru.erdc.isup.supportbot.message.service;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;
import ru.erdc.isup.supportbot.AbstractIntegrationTest;
import ru.erdc.isup.supportbot.ai.provider.ScriptedAiProvider;
import ru.erdc.isup.supportbot.message.dto.MessagePairReadDto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

class DialogCreationRaceTest extends AbstractIntegrationTest {
    private static final String OWNER = "dialog-creation-race";

    @Autowired private DialogService dialogService;
    @Autowired private ScriptedAiProvider provider;
    @Autowired private JdbcTemplate jdbcTemplate;
    @MockitoSpyBean private TransactionTemplate transactionTemplate;

    @AfterEach
    void cleanUp() {
        provider.reset();
        jdbcTemplate.update("DELETE FROM support_bot.message WHERE dialog_id IN "
                + "(SELECT id FROM support_bot.dialog WHERE owner_keycloak_id = ?)", OWNER);
        jdbcTemplate.update("DELETE FROM support_bot.dialog WHERE owner_keycloak_id = ?", OWNER);
    }

    @Test
    void dialogIsRegisteredBeforeCreationCommit() throws Exception {
        CountDownLatch committed = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(invocation -> {
            Object result = invocation.callRealMethod();
            if (Thread.currentThread().getName().equals("creation-race")) {
                committed.countDown();
                release.await(30, TimeUnit.SECONDS);
            }
            return result;
        }).when(transactionTemplate).execute(any());
        ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> new Thread(runnable, "creation-race"));
        UUID requestId = UUID.randomUUID();
        try {
            Future<MessagePairReadDto> first = executor.submit(
                    () -> dialogService.createDialog(OWNER, requestId, "Первый текст"));
            assertTrue(committed.await(10, TimeUnit.SECONDS));

            UUID dialogId = jdbcTemplate.queryForObject(
                    "SELECT id FROM support_bot.dialog WHERE owner_keycloak_id = ? AND creation_request_id = ?",
                    UUID.class, OWNER, requestId);
            Map<UUID, Object> activeDialogs = (Map<UUID, Object>) ReflectionTestUtils.getField(dialogService, "activeDialogs");
            assertTrue(activeDialogs.containsKey(dialogId), "Новый диалог не зарегистрирован до commit");

            release.countDown();
            MessagePairReadDto created = first.get(20, TimeUnit.SECONDS);
            assertEquals("Первый текст", created.dialog().title());
            assertEquals("Первый текст", created.messages().getFirst().text());
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
    }
}
