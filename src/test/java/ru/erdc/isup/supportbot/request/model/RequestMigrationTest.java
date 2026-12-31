package ru.erdc.isup.supportbot.request.model;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import ru.erdc.isup.supportbot.AbstractIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequestMigrationTest extends AbstractIntegrationTest {

    @Test
    void migratesBothLegacyTypesWithoutDataLoss() throws Exception {
        String database = "legacy_unified_request";
        try (Connection connection = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE " + database);
        }
        String legacyUrl = POSTGRES.getJdbcUrl().replace("/support_bot", "/" + database);
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                legacyUrl, POSTGRES.getUsername(), POSTGRES.getPassword());
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA support_bot");
        }
        migrate(dataSource, "classpath:db/legacy-master.xml");
        migrate(dataSource, "classpath:db/changelog/changelog-1.4.xml");
        UUID bugId = UUID.randomUUID();
        UUID escalationId = UUID.randomUUID();
        UUID bugConfirmation = UUID.randomUUID();
        UUID escalationConfirmation = UUID.randomUUID();
        UUID olderDuplicateId = UUID.randomUUID();
        UUID latestDuplicateId = UUID.randomUUID();
        insertLegacyRows(new JdbcTemplate(dataSource), bugId, escalationId, bugConfirmation, escalationConfirmation,
                olderDuplicateId, latestDuplicateId);

        migrate(dataSource, "classpath:db/master.xml");

        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM support_bot.request", Integer.class));
        Map<String, Object> bug = jdbc.queryForMap("SELECT * FROM support_bot.request WHERE id = ?", bugId);
        assertEquals("BUG_REPORT", bug.get("request_type"));
        assertEquals("Сбой отчёта", bug.get("title"));
        assertEquals("BUG-000042", bug.get("number"));
        assertEquals(3, bug.get("revision"));
        String bugDescription = (String) bug.get("description");
        for (String expected : List.of("Описание дефекта", "Открыть отчёт", "Отчёт отображается",
                "Пустая страница", "2026-01-01T10:15:30.000000Z", "Аналитик", "Отчёт 42", "production")) {
            assertTrue(bugDescription.contains(expected), expected);
        }
        Map<String, Object> escalation = jdbc.queryForMap("SELECT * FROM support_bot.request WHERE id = ?", escalationId);
        assertEquals("ESCALATION", escalation.get("request_type"));
        assertEquals("Обращение к специалисту", escalation.get("title"));
        assertEquals("ESC-000007", escalation.get("number"));
        String escalationDescription = (String) escalation.get("description");
        assertTrue(escalationDescription.contains("Нужен доступ"));
        assertTrue(escalationDescription.contains("Недостаточно прав"));
        assertFalse(bug.containsKey("confirmation_request_id"));
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM support_bot.request WHERE id = ?", Integer.class, olderDuplicateId));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM support_bot.request WHERE id = ?", Integer.class, latestDuplicateId));
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'support_bot' "
                        + "AND table_name = 'confirmation_request'", Integer.class));
        assertEquals(1, jdbc.queryForObject("""
                SELECT COUNT(*) FROM pg_constraint
                WHERE conrelid = 'support_bot.request'::regclass AND contype = 'u'
                  AND pg_get_constraintdef(oid) = 'UNIQUE (dialog_id)'
                """, Integer.class));

        migrate(dataSource, "classpath:db/master.xml");
        assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM support_bot.request", Integer.class));
    }

    private void insertLegacyRows(JdbcTemplate jdbc, UUID bugId, UUID escalationId,
                                  UUID bugConfirmation, UUID escalationConfirmation,
                                  UUID olderDuplicateId, UUID latestDuplicateId) {
        UUID dialogId = UUID.randomUUID();
        UUID messageId = UUID.randomUUID();
        Instant createdAt = Instant.parse("2026-01-01T00:00:00Z");
        Instant updatedAt = Instant.parse("2026-01-02T00:00:00Z");
        jdbc.update("""
                INSERT INTO support_bot.dialog (
                    id, owner_keycloak_id, creation_request_id, title, status,
                    started_at, last_activity_at, created_at, updated_at
                ) VALUES (?, 'legacy-owner', ?, 'Legacy', 'ACTIVE', ?, ?, ?, ?)
                """, dialogId, UUID.randomUUID(), Timestamp.from(createdAt), Timestamp.from(updatedAt),
                Timestamp.from(createdAt), Timestamp.from(updatedAt));
        jdbc.update("""
                INSERT INTO support_bot.message (
                    id, dialog_id, author, text, client_request_id, created_at, simulated, updated_at
                ) VALUES (?, ?, 'USER', 'Сбой', ?, ?, false, ?)
                """, messageId, dialogId, UUID.randomUUID(), Timestamp.from(createdAt), Timestamp.from(createdAt));
        jdbc.update("""
                INSERT INTO support_bot.bug_report (
                    id, dialog_id, source_message_id, reporter_keycloak_id, status, priority, revision,
                    title, description, steps, expected_result, actual_result, occurred_at,
                    reporter_role, object_reference, environment, number, confirmation_request_id,
                    created_at, updated_at, confirmed_at
                ) VALUES (?, ?, ?, 'legacy-owner', 'PENDING', 'HIGH', 3,
                          'Сбой отчёта', 'Описание дефекта', 'Открыть отчёт', 'Отчёт отображается',
                          'Пустая страница', '2026-01-01T10:15:30Z', 'Аналитик', 'Отчёт 42', 'production',
                          'BUG-000042', ?, ?, ?, ?)
                """, bugId, dialogId, messageId, bugConfirmation, Timestamp.from(createdAt),
                Timestamp.from(updatedAt), Timestamp.from(updatedAt));
        UUID escalationDialogId = UUID.randomUUID();
        UUID escalationMessageId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO support_bot.dialog (
                    id, owner_keycloak_id, creation_request_id, title, status,
                    started_at, last_activity_at, created_at, updated_at
                ) VALUES (?, 'legacy-owner', ?, 'Legacy escalation', 'ACTIVE', ?, ?, ?, ?)
                """, escalationDialogId, UUID.randomUUID(), Timestamp.from(createdAt), Timestamp.from(updatedAt),
                Timestamp.from(createdAt), Timestamp.from(updatedAt));
        jdbc.update("""
                INSERT INTO support_bot.message (
                    id, dialog_id, author, text, client_request_id, created_at, simulated, updated_at
                ) VALUES (?, ?, 'USER', 'Эскалация', ?, ?, false, ?)
                """, escalationMessageId, escalationDialogId, UUID.randomUUID(), Timestamp.from(createdAt),
                Timestamp.from(createdAt));
        jdbc.update("""
                INSERT INTO support_bot.escalation (
                    id, dialog_id, source_message_id, reporter_keycloak_id, status, priority, revision,
                    request_text, reason, number, confirmation_request_id, created_at, updated_at, confirmed_at
                ) VALUES (?, ?, ?, 'legacy-owner', 'PENDING', 'NORMAL', 2,
                          'Нужен доступ', 'Недостаточно прав', 'ESC-000007', ?, ?, ?, ?)
                """, escalationId, escalationDialogId, escalationMessageId, escalationConfirmation,
                Timestamp.from(createdAt), Timestamp.from(updatedAt), Timestamp.from(updatedAt));
        UUID duplicateDialogId = UUID.randomUUID();
        UUID duplicateMessageId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO support_bot.dialog (
                    id, owner_keycloak_id, creation_request_id, title, status,
                    started_at, last_activity_at, created_at, updated_at
                ) VALUES (?, 'legacy-owner', ?, 'Legacy duplicates', 'ACTIVE', ?, ?, ?, ?)
                """, duplicateDialogId, UUID.randomUUID(), Timestamp.from(createdAt), Timestamp.from(updatedAt),
                Timestamp.from(createdAt), Timestamp.from(updatedAt));
        jdbc.update("""
                INSERT INTO support_bot.message (
                    id, dialog_id, author, text, client_request_id, created_at, simulated, updated_at
                ) VALUES (?, ?, 'USER', 'Дубли', ?, ?, false, ?)
                """, duplicateMessageId, duplicateDialogId, UUID.randomUUID(), Timestamp.from(createdAt),
                Timestamp.from(createdAt));
        jdbc.update("""
                INSERT INTO support_bot.bug_report (
                    id, dialog_id, source_message_id, reporter_keycloak_id, status, priority, revision,
                    title, description, steps, expected_result, actual_result,
                    number, confirmation_request_id, created_at, updated_at, confirmed_at
                ) VALUES (?, ?, ?, 'legacy-owner', 'PENDING', 'NORMAL', 1, 'Старая запись', 'Описание',
                          'Шаги', 'Ожидание', 'Факт', 'BUG-000100', ?, ?, ?, ?),
                         (?, ?, ?, 'legacy-owner', 'PENDING', 'NORMAL', 1, 'Последняя запись', 'Описание',
                          'Шаги', 'Ожидание', 'Факт', 'BUG-000101', ?, ?, ?, ?)
                """, olderDuplicateId, duplicateDialogId, duplicateMessageId, UUID.randomUUID(),
                Timestamp.from(createdAt), Timestamp.from(updatedAt), Timestamp.from(updatedAt),
                latestDuplicateId, duplicateDialogId, duplicateMessageId, UUID.randomUUID(),
                Timestamp.from(Instant.parse("2026-01-03T00:00:00Z")),
                Timestamp.from(Instant.parse("2026-01-04T00:00:00Z")),
                Timestamp.from(Instant.parse("2026-01-04T00:00:00Z")));
        jdbc.update("""
                INSERT INTO support_bot.confirmation_request (
                    reporter_keycloak_id, request_id, request_type, request_record_id, revision
                ) VALUES ('legacy-owner', ?, 'BUG_REPORT', ?, 3),
                         ('legacy-owner', ?, 'ESCALATION', ?, 2)
                """, bugConfirmation, bugId, escalationConfirmation, escalationId);
    }

    private void migrate(DriverManagerDataSource dataSource, String changeLog) throws Exception {
        liquibase.integration.spring.SpringLiquibase liquibase = new liquibase.integration.spring.SpringLiquibase();
        liquibase.setDataSource(dataSource);
        liquibase.setChangeLog(changeLog);
        liquibase.setDefaultSchema("support_bot");
        liquibase.setLiquibaseSchema("support_bot");
        liquibase.afterPropertiesSet();
    }
}
