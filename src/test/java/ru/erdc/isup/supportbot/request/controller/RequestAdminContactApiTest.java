package ru.erdc.isup.supportbot.request.controller;

import feign.FeignException;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtBearerTokenAuthenticationConverter;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ru.erdc.isup.current.dto.ClientUserDto;
import ru.erdc.isup.supportbot.AbstractIntegrationTest;
import ru.erdc.isup.supportbot.common.enumeration.RequestType;
import ru.erdc.isup.supportbot.request.service.ReporterContactService;
import ru.erdc.isup.supportbot.security.client.CurrentDataFeignClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RequestAdminContactApiTest extends AbstractIntegrationTest {
    private static final String OWNER = "10000000-0000-4000-8000-0000000000b1";
    private static final String ADMIN = "10000000-0000-4000-8000-0000000000b2";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ReporterContactService reporterContactService;
    @MockitoBean private CurrentDataFeignClient currentDataFeignClient;

    @AfterEach
    void cleanUp() {
        RequestTestFixtures.clean(jdbc, OWNER);
    }

    @Test
    void availableEmailIsReturnedWithRequestAndHistory() throws Exception {
        UUID requestId = confirmedRequest();
        ClientUserDto user = new ClientUserDto();
        user.setEmail("synthetic@example.test");
        when(currentDataFeignClient.getUserByKeycloakId(UUID.fromString(OWNER))).thenReturn(user);

        mockMvc.perform(get("/admin/requests/{id}", requestId).with(authentication(bearerToken(ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.request.number").value(org.hamcrest.Matchers.startsWith("TEST-")))
                .andExpect(jsonPath("$.messages.length()").value(2))
                .andExpect(jsonPath("$.reporterContact.status").value("AVAILABLE"))
                .andExpect(jsonPath("$.reporterContact.email").value("synthetic@example.test"));

        verify(currentDataFeignClient).getUserByKeycloakId(UUID.fromString(OWNER));
    }

    @Test
    void blankEmailHasSeparateNotProvidedStatus() throws Exception {
        UUID requestId = confirmedRequest();
        when(currentDataFeignClient.getUserByKeycloakId(UUID.fromString(OWNER)))
                .thenReturn(new ClientUserDto());

        mockMvc.perform(get("/admin/requests/{id}", requestId).with(authentication(bearerToken(ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages.length()").value(2))
                .andExpect(jsonPath("$.reporterContact.status").value("NOT_PROVIDED"))
                .andExpect(jsonPath("$.reporterContact.email").doesNotExist());
    }

    @Test
    void notFoundAndUnavailableDoNotBlockRequestDetails() throws Exception {
        UUID firstRequest = confirmedRequest();
        when(currentDataFeignClient.getUserByKeycloakId(UUID.fromString(OWNER)))
                .thenThrow(mock(FeignException.class));

        mockMvc.perform(get("/admin/requests/{id}", firstRequest).with(authentication(bearerToken(ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.request.number").value(org.hamcrest.Matchers.startsWith("TEST-")))
                .andExpect(jsonPath("$.messages.length()").value(2))
                .andExpect(jsonPath("$.reporterContact.status").value("UNAVAILABLE"))
                .andExpect(jsonPath("$.reporterContact.email").doesNotExist());

        UUID secondRequest = confirmedRequest();
        mockMvc.perform(get("/admin/requests/{id}", secondRequest).with(authentication(bearerToken(ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages.length()").value(2))
                .andExpect(jsonPath("$.reporterContact.status").value("UNAVAILABLE"));
    }

    @Test
    void malformedReporterIdDoesNotCallCurrentData() {
        assertEquals("UNAVAILABLE", reporterContactService.find("not-a-uuid").status().name());
        verifyNoInteractions(currentDataFeignClient);
    }

    private UUID confirmedRequest() {
        UUID dialogId = RequestTestFixtures.dialog(jdbc, OWNER, true);
        UUID sourceMessageId = RequestTestFixtures.messagePair(jdbc, dialogId);
        UUID id = RequestTestFixtures.request(jdbc, dialogId, sourceMessageId, OWNER,
                RequestType.BUG_REPORT, "Заголовок", "Описание");
        jdbc.update("UPDATE support_bot.request SET status = 'PENDING', number = ?, "
                + "confirmed_at = created_at WHERE id = ?", "TEST-" + id.toString().substring(0, 8), id);
        return id;
    }

    private AbstractAuthenticationToken bearerToken(String subject) {
        Jwt jwt = Jwt.withTokenValue("test-token").header("alg", "none").subject(subject).build();
        return new JwtBearerTokenAuthenticationConverter().convert(jwt);
    }
}
