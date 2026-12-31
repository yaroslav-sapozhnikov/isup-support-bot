package ru.erdc.isup.supportbot.request.controller;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtBearerTokenAuthenticationConverter;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.erdc.isup.supportbot.AbstractIntegrationTest;
import ru.erdc.isup.supportbot.common.enumeration.RequestType;
import ru.erdc.isup.supportbot.request.dto.RequestConfirmDto;
import ru.erdc.isup.supportbot.request.dto.RequestReadDto;
import ru.erdc.isup.supportbot.request.enumeration.RequestStatus;
import ru.erdc.isup.supportbot.request.service.RequestService;
import ru.erdc.isup.supportbot.security.client.CurrentDataFeignClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RequestAdminApiTest extends AbstractIntegrationTest {
    private static final String OWNER = "10000000-0000-4000-8000-0000000000c1";
    private static final String ADMIN = "10000000-0000-4000-8000-0000000000c2";

    @Autowired
    private RequestService requests;
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbc;
    @MockitoBean
    private CurrentDataFeignClient currentDataFeignClient;

    @AfterEach
    void cleanUp() {
        RequestTestFixtures.clean(jdbc, OWNER);
    }

    @Test
    void adminReadsByIdAndFiltersByType() throws Exception {
        UUID bugId = request(RequestType.BUG_REPORT, false);
        UUID escalationId = request(RequestType.ESCALATION, false);
        UUID formingId = request(RequestType.ESCALATION, false);
        requests.confirm(OWNER, bugId, new RequestConfirmDto(1));
        requests.confirm(OWNER, escalationId, new RequestConfirmDto(1));
        requests.changeStatus(escalationId, RequestStatus.IN_PROGRESS);
        jdbc.update("UPDATE support_bot.request SET created_at = ? WHERE id = ?",
                java.sql.Timestamp.from(Instant.parse("2025-12-29T00:00:00Z")), bugId);
        jdbc.update("UPDATE support_bot.request SET created_at = ? WHERE id = ?",
                java.sql.Timestamp.from(Instant.parse("2025-12-30T00:00:00Z")), escalationId);
        jdbc.update("UPDATE support_bot.request SET created_at = ? WHERE id = ?",
                java.sql.Timestamp.from(Instant.parse("2025-12-31T00:00:00Z")), formingId);

        mockMvc.perform(get("/admin/requests").with(authentication(bearerToken(ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requests.length()").value(2))
                .andExpect(jsonPath("$.requests[0].id").value(bugId.toString()))
                .andExpect(jsonPath("$.requests[1].id").value(escalationId.toString()));
        mockMvc.perform(get("/admin/requests").param("type", "BUG_REPORT")
                        .with(authentication(bearerToken(ADMIN))))
                .andExpect(status().isOk()).andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.requests.length()").value(1))
                .andExpect(jsonPath("$.requests[0].id").value(bugId.toString()))
                .andExpect(jsonPath("$.requests[0].description").value("Описание"));
        mockMvc.perform(get("/admin/requests").param("status", "IN_PROGRESS")
                        .with(authentication(bearerToken(ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requests.length()").value(1))
                .andExpect(jsonPath("$.requests[0].id").value(escalationId.toString()));
        mockMvc.perform(get("/admin/requests").param("type", "ESCALATION").param("status", "IN_PROGRESS")
                        .with(authentication(bearerToken(ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requests.length()").value(1))
                .andExpect(jsonPath("$.requests[0].id").value(escalationId.toString()));
        mockMvc.perform(get("/admin/requests/{id}", bugId).with(authentication(bearerToken(ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.request.number").value(org.hamcrest.Matchers.startsWith("BUG-")))
                .andExpect(jsonPath("$.request.title").value("Заголовок"))
                .andExpect(jsonPath("$.messages.length()").value(2))
                .andExpect(jsonPath("$.messages[0].text").value("Исходное сообщение"));
        mockMvc.perform(get("/admin/requests/{id}", formingId).with(authentication(bearerToken(ADMIN))))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("REQUEST_NOT_FOUND"));
    }

    @Test
    void statusChangesAndConfirmationReplayKeepRegistration() throws Exception {
        UUID requestId = request(RequestType.ESCALATION, false);
        RequestReadDto confirmed = requests.confirm(OWNER, requestId, new RequestConfirmDto(1));

        mockMvc.perform(patch("/admin/requests/{id}/status", requestId)
                        .with(authentication(bearerToken(ADMIN))).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESOLVED\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.number").value(confirmed.number()))
                .andExpect(jsonPath("$.description").value("Описание"));
        Instant changedAt = jdbc.queryForObject("SELECT updated_at FROM support_bot.request WHERE id = ?",
                java.sql.Timestamp.class, requestId).toInstant();
        mockMvc.perform(patch("/admin/requests/{id}/status", requestId)
                        .with(authentication(bearerToken(ADMIN))).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESOLVED\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.updatedAt").value(changedAt.toString()));
        mockMvc.perform(patch("/admin/requests/{id}/status", requestId)
                        .with(authentication(bearerToken(ADMIN))).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        RequestReadDto replay = requests.confirm(OWNER, requestId, new RequestConfirmDto(1));
        assertEquals(confirmed.number(), replay.number());
        assertEquals(confirmed.confirmedAt(), replay.confirmedAt());
        assertEquals(RequestStatus.IN_PROGRESS, replay.status());
    }

    @Test
    void adminValidationSecurityAndOpenApi() throws Exception {
        UUID requestId = request(RequestType.ESCALATION, false);
        requests.confirm(OWNER, requestId, new RequestConfirmDto(1));

        mockMvc.perform(get("/admin/requests")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/admin/requests").param("status", "UNKNOWN")
                        .with(authentication(bearerToken(ADMIN))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mockMvc.perform(get("/admin/requests").param("status", "FORMING")
                        .with(authentication(bearerToken(ADMIN))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mockMvc.perform(patch("/admin/requests/{id}/status", requestId)
                        .with(authentication(bearerToken(ADMIN))).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"FORMING\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mockMvc.perform(get("/v3/api-docs").with(authentication(bearerToken(ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/admin/requests'].get").exists())
                .andExpect(jsonPath("$.paths['/admin/requests/{id}'].get").exists())
                .andExpect(jsonPath("$.paths['/admin/requests/{id}/status'].patch").exists())
                .andExpect(jsonPath("$.paths['/admin/requests/{type}/{id}']").doesNotExist())
                .andExpect(jsonPath("$.components.schemas.RequestConfirmDto.properties.revision").exists())
                .andExpect(jsonPath("$.components.schemas.RequestConfirmDto.properties.requestId").doesNotExist())
                .andExpect(jsonPath("$.components.schemas.DialogDetailsReadDto.properties.request").exists())
                .andExpect(jsonPath("$.components.schemas.DialogDetailsReadDto.properties.requests").doesNotExist());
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
