package ru.erdc.isup.supportbot.request.controller;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import ru.erdc.isup.supportbot.AbstractIntegrationTest;
import ru.erdc.isup.supportbot.common.enumeration.RequestType;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RequestAnalyticsApiTest extends AbstractIntegrationTest {
    private static final String OWNER = "10000000-0000-4000-8000-0000000000a1";
    private static final String ADMIN = "10000000-0000-4000-8000-0000000000a2";
    private static final Instant NOW = Instant.parse("2026-06-30T12:00:00Z");

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @MockitoBean private Clock clock;

    @BeforeEach
    void fixClock() {
        when(clock.instant()).thenReturn(NOW);
    }

    @AfterEach
    void cleanUp() {
        RequestTestFixtures.clean(jdbc, OWNER);
    }

    @Test
    void returnsNineHandCalculatedCountsAtSlidingBoundaries() throws Exception {
        confirmed(RequestType.BUG_REPORT, "PENDING", NOW);
        confirmed(RequestType.ESCALATION, "IN_PROGRESS", NOW.minusSeconds(24 * 60 * 60));
        confirmed(RequestType.BUG_REPORT, "RESOLVED", NOW.minusSeconds(24 * 60 * 60 + 1));
        confirmed(RequestType.ESCALATION, "CANCELLED", NOW.minusSeconds(30L * 24 * 60 * 60));
        confirmed(RequestType.BUG_REPORT, "PENDING", NOW.minusSeconds(30L * 24 * 60 * 60 + 1));
        RequestTestFixtures.request(jdbc, RequestTestFixtures.dialog(jdbc, OWNER, true),
                RequestTestFixtures.messagePair(jdbc, RequestTestFixtures.dialog(jdbc, OWNER, true)), OWNER,
                RequestType.ESCALATION, "Черновик", "Не входит");

        mockMvc.perform(get("/admin/analytics/requests").with(authentication(bearerToken(ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allTime.total").value(5))
                .andExpect(jsonPath("$.allTime.bugReports").value(3))
                .andExpect(jsonPath("$.allTime.escalations").value(2))
                .andExpect(jsonPath("$.last24Hours.total").value(2))
                .andExpect(jsonPath("$.last24Hours.bugReports").value(1))
                .andExpect(jsonPath("$.last24Hours.escalations").value(1))
                .andExpect(jsonPath("$.last30Days.total").value(4))
                .andExpect(jsonPath("$.last30Days.bugReports").value(2))
                .andExpect(jsonPath("$.last30Days.escalations").value(2));
    }

    @Test
    void emptyPeriodIsZeroAndNextCallReadsNewRows() throws Exception {
        mockMvc.perform(get("/admin/analytics/requests").with(authentication(bearerToken(ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allTime.total").value(0))
                .andExpect(jsonPath("$.last24Hours.total").value(0))
                .andExpect(jsonPath("$.last30Days.total").value(0));

        confirmed(RequestType.BUG_REPORT, "PENDING", NOW);

        mockMvc.perform(get("/admin/analytics/requests").with(authentication(bearerToken(ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allTime.total").value(1))
                .andExpect(jsonPath("$.allTime.bugReports").value(1))
                .andExpect(jsonPath("$.allTime.escalations").value(0))
                .andExpect(jsonPath("$.last24Hours.total").value(1))
                .andExpect(jsonPath("$.last30Days.total").value(1));
    }

    private void confirmed(RequestType type, String status, Instant confirmedAt) {
        UUID dialogId = RequestTestFixtures.dialog(jdbc, OWNER, true);
        UUID sourceMessageId = RequestTestFixtures.messagePair(jdbc, dialogId);
        UUID id = RequestTestFixtures.request(jdbc, dialogId, sourceMessageId, OWNER, type,
                "Заголовок", "Описание");
        jdbc.update("UPDATE support_bot.request SET status = ?, number = ?, confirmed_at = ?, created_at = ?, updated_at = ? WHERE id = ?",
                status, "TEST-" + id.toString().substring(0, 8), Timestamp.from(confirmedAt),
                Timestamp.from(confirmedAt), Timestamp.from(NOW), id);
    }

    private AbstractAuthenticationToken bearerToken(String subject) {
        Jwt jwt = Jwt.withTokenValue("test-token").header("alg", "none").subject(subject).build();
        return new JwtBearerTokenAuthenticationConverter().convert(jwt);
    }
}
