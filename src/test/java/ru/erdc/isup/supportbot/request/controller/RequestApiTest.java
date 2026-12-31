package ru.erdc.isup.supportbot.request.controller;

import java.util.UUID;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtBearerTokenAuthenticationConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.erdc.isup.supportbot.AbstractIntegrationTest;
import ru.erdc.isup.supportbot.common.enumeration.RequestType;
import ru.erdc.isup.supportbot.common.exception.RequestIdConflictException;
import ru.erdc.isup.supportbot.common.exception.RequestOperationException;
import ru.erdc.isup.supportbot.request.dto.RequestConfirmDto;
import ru.erdc.isup.supportbot.request.dto.RequestReadDto;
import ru.erdc.isup.supportbot.request.dto.RequestUpdateDto;
import ru.erdc.isup.supportbot.request.enumeration.RequestStatus;
import ru.erdc.isup.supportbot.request.service.RequestService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("API единых обращений")
class RequestApiTest extends AbstractIntegrationTest {
    private static final String OWNER = "10000000-0000-4000-8000-0000000000b1";
    private static final String OTHER = "10000000-0000-4000-8000-0000000000b2";

    @Autowired
    private RequestService requests;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private MockMvc mockMvc;

    @AfterEach
    void cleanUp() {
        RequestTestFixtures.clean(jdbc, OWNER);
        RequestTestFixtures.clean(jdbc, OTHER);
    }

    @Test
    void putAndConfirmUseUnifiedPaths() throws Exception {
        UUID requestId = request(RequestType.BUG_REPORT, false);

        mockMvc.perform(put("/requests/{id}", requestId).with(authentication(bearerToken(OWNER)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"revision\":1,\"title\":\"Сбой отчёта\","
                                + "\"description\":\"## Описание\\nПустая страница\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("BUG_REPORT"))
                .andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.title").value("Сбой отчёта"))
                .andExpect(jsonPath("$.description").value("## Описание\nПустая страница"))
                .andExpect(jsonPath("$.bugReport").doesNotExist())
                .andExpect(jsonPath("$.manualFields").doesNotExist());

        mockMvc.perform(post("/requests/{id}/confirm", requestId).with(authentication(bearerToken(OWNER)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"revision\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.number").value(org.hamcrest.Matchers.startsWith("BUG-")))
                .andExpect(jsonPath("$.confirmedAt").exists());
    }

    @Test
    void putAllowsBlankInClosedDialogButConfirmRejectsIt() throws Exception {
        UUID requestId = request(RequestType.ESCALATION, true);

        mockMvc.perform(put("/requests/{id}", requestId).with(authentication(bearerToken(OWNER)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"revision\":1,\"title\":\" \",\"description\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").doesNotExist())
                .andExpect(jsonPath("$.description").doesNotExist())
                .andExpect(jsonPath("$.revision").value(2));

        mockMvc.perform(post("/requests/{id}/confirm", requestId).with(authentication(bearerToken(OWNER)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"revision\":2}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DRAFT_INCOMPLETE"));
    }

    @Test
    void exactStalePutReplayReturnsCurrentButChangedRevisionConflicts() {
        UUID requestId = request(RequestType.BUG_REPORT, false);
        RequestUpdateDto second = new RequestUpdateDto(1, "Новый заголовок", "Новое описание");
        RequestReadDto updated = requests.update(OWNER, requestId, second);
        assertEquals(2, updated.revision());

        RequestReadDto replay = requests.update(OWNER, requestId, second);
        assertEquals(2, replay.revision());
        assertEquals("Новый заголовок", replay.title());

        RequestOperationException conflict = assertThrows(RequestOperationException.class,
                () -> requests.update(OWNER, requestId, new RequestUpdateDto(1, "Другое", "Описание")));
        assertEquals("DRAFT_REVISION_CONFLICT", conflict.code().name());
    }

    @Test
    void updateAndConfirmRejectOtherOwner() {
        UUID requestId = request(RequestType.BUG_REPORT, false);

        assertThrows(RequestOperationException.class,
                () -> requests.update(OTHER, requestId, new RequestUpdateDto(1, "Чужой", "Текст")));
        assertThrows(RequestOperationException.class, () -> requests.confirm(
                OTHER, requestId, new RequestConfirmDto(1)));
    }

    @Test
    void concurrentConfirmKeepsOneNumber() throws Exception {
        UUID requestId = request(RequestType.BUG_REPORT, false);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<RequestReadDto> first = executor.submit(() -> {
                start.await();
                return requests.confirm(OWNER, requestId, new RequestConfirmDto(1));
            });
            Future<RequestReadDto> second = executor.submit(() -> {
                start.await();
                return requests.confirm(OWNER, requestId, new RequestConfirmDto(1));
            });
            start.countDown();

            RequestReadDto firstResult = first.get(5, TimeUnit.SECONDS);
            RequestReadDto secondResult = second.get(5, TimeUnit.SECONDS);
            assertEquals(firstResult.number(), secondResult.number());
            assertEquals(firstResult.confirmedAt(), secondResult.confirmedAt());
            assertEquals(1, jdbc.queryForObject(
                    "SELECT COUNT(*) FROM support_bot.request WHERE id = ? AND status <> 'FORMING'",
                    Integer.class, requestId));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void confirmationsAreIndependentAndChangedRevisionConflicts() {
        UUID bugId = request(RequestType.BUG_REPORT, false);
        UUID escalationId = request(RequestType.ESCALATION, false);

        RequestReadDto bug = requests.confirm(OWNER, bugId, new RequestConfirmDto(1));
        RequestReadDto escalation = requests.confirm(OWNER, escalationId, new RequestConfirmDto(1));

        assertEquals(RequestStatus.PENDING, bug.status());
        assertEquals(RequestStatus.PENDING, escalation.status());
        assertTrue(bug.number().startsWith("BUG-"));
        assertTrue(escalation.number().startsWith("ESC-"));
        RequestReadDto replay = requests.confirm(OWNER, bugId, new RequestConfirmDto(1));
        assertEquals(bug.number(), replay.number());
        assertEquals(bug.confirmedAt(), replay.confirmedAt());
        assertThrows(RequestIdConflictException.class,
                () -> requests.confirm(OWNER, bugId, new RequestConfirmDto(2)));
    }

    @Test
    void normalizedBlankDraftCanBeFilledAndConfirmed() {
        UUID requestId = request(RequestType.ESCALATION, false);
        RequestReadDto cleared = requests.update(OWNER, requestId, new RequestUpdateDto(1, null, " "));
        assertNull(cleared.title());
        assertNull(cleared.description());
        RequestReadDto filled = requests.update(OWNER, requestId,
                new RequestUpdateDto(2, "Нужен специалист", "Недостаточно прав"));
        assertEquals(3, filled.revision());

        RequestReadDto confirmed = requests.confirm(OWNER, requestId,
                new RequestConfirmDto(3));
        assertEquals(RequestStatus.PENDING, confirmed.status());
        assertTrue(confirmed.number().startsWith("ESC-"));
    }

    private UUID request(RequestType type, boolean closed) {
        UUID dialogId = RequestTestFixtures.dialog(jdbc, OWNER, closed);
        UUID messageId = RequestTestFixtures.messagePair(jdbc, dialogId);
        return RequestTestFixtures.request(jdbc, dialogId, messageId, OWNER, type, "Заголовок", "Описание");
    }

    private AbstractAuthenticationToken bearerToken(String owner) {
        Jwt jwt = Jwt.withTokenValue("test").header("alg", "none").subject(owner).build();
        return new JwtBearerTokenAuthenticationConverter().convert(jwt);
    }
}
