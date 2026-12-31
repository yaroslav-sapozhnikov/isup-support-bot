package ru.erdc.isup.supportbot.message.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.erdc.isup.supportbot.AbstractIntegrationTest;
import ru.erdc.isup.supportbot.ai.model.record.AnswerResult;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationResult;
import ru.erdc.isup.supportbot.ai.provider.ScriptedAiProvider;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.ClarificationResult;
import ru.erdc.isup.supportbot.common.enumeration.Intent;
import ru.erdc.isup.supportbot.common.enumeration.RequestConfirmation;
import ru.erdc.isup.supportbot.common.enumeration.RequestType;
import ru.erdc.isup.supportbot.message.dto.MessagePairReadDto;
import ru.erdc.isup.supportbot.request.dto.RequestConfirmDto;
import ru.erdc.isup.supportbot.request.dto.RequestReadDto;
import ru.erdc.isup.supportbot.request.service.RequestService;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Ручной probe сохранности 1000 обращений; не входит в стандартный набор Surefire. */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class LoadIntegrityProbe extends AbstractIntegrationTest {
    private static final String OWNER = "00000000-0000-4000-8000-000000001000";

    @Autowired private DialogService dialogs;
    @Autowired private RequestService requests;
    @Autowired private ScriptedAiProvider provider;
    @Autowired private SupportBotProperties properties;
    @Autowired private JdbcTemplate jdbc;

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM support_bot.message_source WHERE message_id IN "
                + "(SELECT id FROM support_bot.message WHERE dialog_id IN "
                + "(SELECT id FROM support_bot.dialog WHERE owner_keycloak_id = ?))", OWNER);
        jdbc.update("DELETE FROM support_bot.request WHERE reporter_keycloak_id = ?", OWNER);
        jdbc.update("DELETE FROM support_bot.message WHERE dialog_id IN "
                + "(SELECT id FROM support_bot.dialog WHERE owner_keycloak_id = ?)", OWNER);
        jdbc.update("DELETE FROM support_bot.dialog WHERE owner_keycloak_id = ?", OWNER);
        properties.getKnowledge().setEnabled(true);
        provider.reset();
    }

    @Test
    void thousandScenariosPreserveIdsAndNumbers() {
        properties.getKnowledge().setEnabled(false);
        Set<UUID> creationRequestIds = new HashSet<>();
        Set<String> requestNumbers = new HashSet<>();
        List<Long> durations = new ArrayList<>();
        for (int index = 0; index < 1000; index++) {
            UUID creationRequestId = UUID.nameUUIDFromBytes(("m5-load-" + index).getBytes(StandardCharsets.UTF_8));
            creationRequestIds.add(creationRequestId);
            long started = System.nanoTime();
            if (index < 400) {
                provider.scriptClassification(classification(Intent.CONSULTATION, Action.ANSWER));
                provider.scriptAnswer(new AnswerResult(Action.ANSWER, "Ответ по ИСУП", List.of(), null, "Stub"));
                MessagePairReadDto pair = dialogs.createDialog(OWNER, creationRequestId, "Вопрос " + index);
                assertEquals(2, pair.messages().size());
            } else {
                RequestType type = index < 700 ? RequestType.BUG_REPORT : RequestType.ESCALATION;
                provider.scriptClassification(classification(type == RequestType.BUG_REPORT
                        ? Intent.BUG_REPORT : Intent.ESCALATION,
                        type == RequestType.BUG_REPORT ? Action.DRAFT_BUG_REPORT : Action.DRAFT_ESCALATION));
                MessagePairReadDto pair = dialogs.createDialog(OWNER, creationRequestId, "Обращение " + index);
                provider.scriptClassification(confirmation(type == RequestType.BUG_REPORT
                        ? Intent.BUG_REPORT : Intent.ESCALATION,
                        type == RequestType.BUG_REPORT ? Action.DRAFT_BUG_REPORT : Action.DRAFT_ESCALATION));
                dialogs.sendMessage(OWNER, pair.dialog().dialogId(), "Да, оформляй");
                RequestReadDto draft = dialogs.readDialog(OWNER, pair.dialog().dialogId()).request();
                RequestReadDto confirmed = requests.confirm(OWNER, draft.id(), new RequestConfirmDto(draft.revision()));
                RequestReadDto replay = requests.confirm(OWNER, draft.id(), new RequestConfirmDto(draft.revision()));
                assertEquals(confirmed.number(), replay.number());
                requestNumbers.add(confirmed.number());
            }
            durations.add((System.nanoTime() - started) / 1_000_000);
            if ((index + 1) % 100 == 0) {
                System.out.println("LOAD_PROBE progress=" + (index + 1));
            }
        }

        assertEquals(1000, creationRequestIds.size());
        assertEquals(600, requestNumbers.size());
        assertEquals(1000, count("SELECT COUNT(DISTINCT creation_request_id) FROM support_bot.dialog "
                + "WHERE owner_keycloak_id = ?", OWNER));
        assertEquals(1000, count("SELECT COUNT(*) FROM support_bot.dialog WHERE owner_keycloak_id = ?", OWNER));
        assertEquals(3200, count("SELECT COUNT(*) FROM support_bot.message WHERE dialog_id IN "
                + "(SELECT id FROM support_bot.dialog WHERE owner_keycloak_id = ?)", OWNER));
        assertEquals(600, count("SELECT COUNT(*) FROM support_bot.request WHERE reporter_keycloak_id = ?", OWNER));
        assertEquals(0, count("SELECT COUNT(*) FROM (SELECT creation_request_id FROM support_bot.dialog "
                + "WHERE owner_keycloak_id = ? GROUP BY creation_request_id HAVING COUNT(*) > 1) duplicates", OWNER));
        assertEquals(0, count("SELECT COUNT(*) FROM (SELECT number FROM support_bot.request "
                + "WHERE reporter_keycloak_id = ? GROUP BY number HAVING COUNT(*) > 1) duplicates", OWNER));

        List<Long> sorted = durations.stream().sorted().toList();
        long totalDuration = durations.stream().mapToLong(Long::longValue).sum();
        System.out.println("LOAD_PROBE RESULT=PASS scenarios=1000 consultations=400 requests=600 messages=3200"
                + " medianMs=" + percentile(sorted, 0.50) + " p95Ms=" + percentile(sorted, 0.95)
                + " maxMs=" + sorted.getLast() + " totalScenarioMs=" + totalDuration);
    }

    private ClassificationResult classification(Intent intent, Action action) {
        return new ClassificationResult(intent, BigDecimal.ONE, action, intent == Intent.CONSULTATION ? "запрос" : null,
                null, ClarificationResult.NOT_APPLICABLE, RequestConfirmation.NOT_APPLICABLE, null, "Stub");
    }

    private ClassificationResult confirmation(Intent intent, Action action) {
        return new ClassificationResult(intent, BigDecimal.ONE, action, null, null,
                ClarificationResult.NOT_APPLICABLE, RequestConfirmation.CONFIRMED, null, "Stub");
    }

    private long percentile(List<Long> sorted, double quantile) {
        return sorted.get((int) Math.ceil(sorted.size() * quantile) - 1);
    }

    private long count(String sql, String owner) {
        Long value = jdbc.queryForObject(sql, Long.class, owner);
        return value == null ? -1 : value;
    }
}
