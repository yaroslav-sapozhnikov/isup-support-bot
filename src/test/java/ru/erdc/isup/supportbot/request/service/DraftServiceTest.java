package ru.erdc.isup.supportbot.request.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;
import ru.erdc.isup.supportbot.ai.model.record.DialogAiContext;
import ru.erdc.isup.supportbot.ai.model.record.DraftResult;
import ru.erdc.isup.supportbot.ai.model.record.RequestData;
import ru.erdc.isup.supportbot.ai.model.record.ScenarioState;
import ru.erdc.isup.supportbot.ai.prompt.PromptRegistry;
import ru.erdc.isup.supportbot.ai.provider.ScriptedAiProvider;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;
import ru.erdc.isup.supportbot.common.enumeration.RequestType;
import ru.erdc.isup.supportbot.request.model.record.DraftGeneration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DraftServiceTest {
    private ScriptedAiProvider provider;
    private SupportBotProperties properties;
    private DraftService service;

    @BeforeEach
    void setUp() {
        provider = new ScriptedAiProvider();
        properties = new SupportBotProperties();
        service = new DraftService(provider, prompts(), properties, new ObjectMapper().findAndRegisterModules());
    }

    @Test
    void bugDraftUsesDedicatedPromptAndUnifiedData() {
        RequestData data = new RequestData("Сбой", "## Описание\nПустая страница");
        provider.scriptDraft(new DraftResult(data, "Stub"));

        DraftGeneration result = service.generate(context("Ошибка"), RequestType.BUG_REPORT, Duration.ofSeconds(1));

        assertEquals(RequestType.BUG_REPORT, result.type());
        assertEquals(Action.DRAFT_BUG_REPORT, result.action());
        assertEquals(data, result.data());
        assertTrue(result.text().contains("перед отправкой"));
        assertEquals("bug prompt", provider.lastDraftRequest().systemPrompt());
        assertEquals("Ошибка", provider.lastDraftRequest().context().currentText());
        assertEquals(1, provider.draftCalls());
    }

    @Test
    void escalationDraftUsesDedicatedPromptAndUnifiedData() {
        RequestData data = new RequestData("Нужен доступ", "## Причина\nНедостаточно прав");
        provider.scriptDraft(new DraftResult(data, "Stub"));

        DraftGeneration result = service.generate(context("Передайте специалисту"),
                RequestType.ESCALATION, Duration.ofSeconds(1));

        assertEquals(Action.DRAFT_ESCALATION, result.action());
        assertEquals(data, result.data());
        assertEquals("escalation prompt", provider.lastDraftRequest().systemPrompt());
    }

    @Test
    void blankDraftIsRejectedWithoutDiagnosticString() {
        for (RequestData data : List.of(
                new RequestData(null, "Описание"),
                new RequestData("Заголовок", " "),
                new RequestData(" ", null))) {
            provider.scriptDraft(new DraftResult(data, "Stub"));
            ProviderException error = assertThrows(ProviderException.class,
                    () -> service.generate(context("Дефект"), RequestType.BUG_REPORT, Duration.ofSeconds(1)));
            assertEquals(ProviderErrorCode.PROVIDER_INVALID_RESPONSE, error.errorCode());
            assertEquals("PROVIDER_INVALID_RESPONSE", error.getMessage());
        }
    }

    @Test
    void fieldLimitsAreEnforcedWithoutTruncation() {
        provider.scriptDraft(new DraftResult(new RequestData("x".repeat(201), "Описание"), "Stub"));
        assertInvalid();
        provider.scriptDraft(new DraftResult(new RequestData("Заголовок", "x".repeat(20001)), "Stub"));
        assertInvalid();
    }

    @Test
    void promptLimitRefusesBeforeProviderCall() {
        DraftGeneration result = service.generate(context("x".repeat(16000)),
                RequestType.ESCALATION, Duration.ofSeconds(1));

        assertEquals(Action.REFUSE, result.action());
        assertEquals(RefusalReason.PROMPT_LIMIT_EXCEEDED, result.refusalReason());
        assertNull(result.data());
        assertEquals(0, provider.draftCalls());
    }

    @Test
    void nullRequestTypeIsRejected() {
        ProviderException error = assertThrows(ProviderException.class,
                () -> service.generate(context("Дефект"), null, Duration.ofSeconds(1)));
        assertEquals(ProviderErrorCode.PROVIDER_INVALID_RESPONSE, error.errorCode());
        assertEquals("PROVIDER_INVALID_RESPONSE", error.getMessage());
    }

    private void assertInvalid() {
        ProviderException error = assertThrows(ProviderException.class,
                () -> service.generate(context("Дефект"), RequestType.BUG_REPORT, Duration.ofSeconds(1)));
        assertEquals(ProviderErrorCode.PROVIDER_INVALID_RESPONSE, error.errorCode());
        assertEquals("PROVIDER_INVALID_RESPONSE", error.getMessage());
    }

    private DialogAiContext context(String text) {
        return new DialogAiContext(List.of(), new ScenarioState(null, false, false, 0), text);
    }

    private PromptRegistry prompts() {
        return new PromptRegistry(resource("classification.md", "classification"),
                resource("consultation-answer.md", "answer"), resource("direct-answer.md", "direct"),
                resource("bug-report-draft.md", "bug prompt"), resource("escalation-draft.md", "escalation prompt"));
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
