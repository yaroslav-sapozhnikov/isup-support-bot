package ru.erdc.isup.supportbot.common.model;


import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import ru.erdc.isup.supportbot.AbstractIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Миграция BaseEntity на существующей базе 1.0–1.3")
class BaseEntityMigrationTest extends AbstractIntegrationTest {

    @Test
    void givenLegacyRows_whenApplyCurrentMaster_thenAuditFieldsAreBackfilledAndStable() throws Exception {
        String database = "legacy_base_entity";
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
        LegacyRows rows = insertLegacyRows(new JdbcTemplate(dataSource));

        migrate(dataSource, "classpath:db/master.xml");

        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        assertTimestamps(jdbc, "dialog", rows.dialogId, rows.startedAt, rows.lastActivityAt);
        assertTimestamps(jdbc, "message", rows.userMessageId, rows.messageCreatedAt, rows.messageCreatedAt);
        assertTimestamps(jdbc, "knowledge_document", rows.versionId, rows.versionCreatedAt, rows.activatedAt);
        assertTimestamps(jdbc, "knowledge_chunk", rows.chunkId, rows.versionCreatedAt, rows.versionCreatedAt);
        assertTimestamps(jdbc, "request", rows.bugReportId, rows.requestCreatedAt, rows.requestUpdatedAt);
        assertTimestamps(jdbc, "request", rows.escalationId, rows.requestCreatedAt, rows.requestUpdatedAt);
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM support_bot.message_source WHERE message_id = ? AND chunk_id = ?",
                Integer.class, rows.botMessageId, rows.chunkId));
        assertEquals(0, jdbc.queryForObject("""
                SELECT COUNT(*) FROM (
                    SELECT created_at, updated_at FROM support_bot.dialog
                    UNION ALL SELECT created_at, updated_at FROM support_bot.message
                    UNION ALL SELECT created_at, updated_at FROM support_bot.knowledge_document
                    UNION ALL SELECT created_at, updated_at FROM support_bot.knowledge_chunk
                    UNION ALL SELECT created_at, updated_at FROM support_bot.request
                ) audit WHERE created_at IS NULL OR updated_at IS NULL OR updated_at < created_at
                """, Integer.class));

        migrate(dataSource, "classpath:db/master.xml");

        assertTimestamps(jdbc, "dialog", rows.dialogId, rows.startedAt, rows.lastActivityAt);
        assertTimestamps(jdbc, "knowledge_document", rows.versionId, rows.versionCreatedAt, rows.activatedAt);
        assertEquals(rows.markdown, jdbc.queryForObject(
                "SELECT markdown FROM support_bot.knowledge_document WHERE id = ?", String.class, rows.versionId));
    }

    private void migrate(DriverManagerDataSource dataSource, String changeLog) throws Exception {
        liquibase.integration.spring.SpringLiquibase liquibase = new liquibase.integration.spring.SpringLiquibase();
        liquibase.setDataSource(dataSource);
        liquibase.setChangeLog(changeLog);
        liquibase.setDefaultSchema("support_bot");
        liquibase.setLiquibaseSchema("support_bot");
        liquibase.afterPropertiesSet();
    }

    private LegacyRows insertLegacyRows(JdbcTemplate jdbc) {
        UUID dialogId = UUID.randomUUID();
        UUID userMessageId = UUID.randomUUID();
        UUID botMessageId = UUID.randomUUID();
        UUID documentId = UUID.randomUUID();
        UUID versionId = UUID.randomUUID();
        UUID chunkId = UUID.randomUUID();
        UUID bugReportId = UUID.randomUUID();
        UUID escalationId = UUID.randomUUID();
        Instant startedAt = Instant.parse("2026-01-01T00:00:00Z");
        Instant lastActivityAt = Instant.parse("2026-01-02T00:00:00Z");
        Instant messageCreatedAt = Instant.parse("2026-01-01T01:00:00Z");
        Instant documentCreatedAt = Instant.parse("2026-01-03T00:00:00Z");
        Instant versionCreatedAt = Instant.parse("2026-01-04T00:00:00Z");
        Instant activatedAt = Instant.parse("2026-01-05T00:00:00Z");
        Instant requestCreatedAt = Instant.parse("2026-01-06T00:00:00Z");
        Instant requestUpdatedAt = Instant.parse("2026-01-07T00:00:00Z");
        jdbc.update("""
                INSERT INTO support_bot.dialog (
                    id, owner_keycloak_id, creation_request_id, title, status, started_at, last_activity_at
                ) VALUES (?, 'legacy-owner', ?, 'Legacy', 'ACTIVE', ?, ?)
                """, dialogId, UUID.randomUUID(), Timestamp.from(startedAt), Timestamp.from(lastActivityAt));
        jdbc.update("""
                INSERT INTO support_bot.message (id, dialog_id, author, text, client_request_id, created_at, simulated)
                VALUES (?, ?, 'USER', 'Question', ?, ?, false)
                """, userMessageId, dialogId, UUID.randomUUID(), Timestamp.from(messageCreatedAt));
        jdbc.update("""
                INSERT INTO support_bot.message (
                    id, dialog_id, author, text, answer_to_id, answer_type, created_at, simulated,
                    intent, confidence, action, chat_model, prompt_bundle_version, prompt_bundle_checksum,
                    knowledge_version_ids
                ) VALUES (?, ?, 'BOT', 'Answer', ?, 'AI', ?, false, 'CONSULTATION', 1.0, 'ANSWER',
                          'Cloud', 'm3-v1', ?, '[]'::jsonb)
                """, botMessageId, dialogId, userMessageId, Timestamp.from(messageCreatedAt), "0".repeat(64));
        jdbc.update("""
                INSERT INTO support_bot.knowledge_document (id, creation_request_id, title, created_by, created_at)
                VALUES (?, ?, 'Document', 'legacy-owner', ?)
                """, documentId, UUID.randomUUID(), Timestamp.from(documentCreatedAt));
        jdbc.update("""
                INSERT INTO support_bot.knowledge_version (
                    id, document_id, version_number, markdown, checksum, status,
                    embedding_provider, embedding_model, embedding_dimensions,
                    created_by, created_at, activated_at
                ) VALUES (?, ?, 1, '# Document', '0123456789012345678901234567890123456789012345678901234567890123',
                          'ACTIVE', 'CLOUD_RU', 'ai-sage/Giga-Embeddings-instruct-480M', 1024,
                          'legacy-owner', ?, ?)
                """, versionId, documentId, Timestamp.from(versionCreatedAt), Timestamp.from(activatedAt));
        jdbc.update("""
                INSERT INTO support_bot.knowledge_chunk (
                    id, version_id, chunk_index, section_title, content, embedding_text, token_count
                ) VALUES (?, ?, 0, 'Section', 'Content', 'Content', 1)
                """, chunkId, versionId);
        jdbc.update("""
                INSERT INTO support_bot.bug_report (
                    id, dialog_id, source_message_id, reporter_keycloak_id,
                    status, priority, revision, created_at, updated_at
                ) VALUES (?, ?, ?, 'legacy-owner', 'FORMING', 'NORMAL', 1, ?, ?)
                """, bugReportId, dialogId, userMessageId, Timestamp.from(requestCreatedAt),
                Timestamp.from(requestUpdatedAt));
        UUID escalationDialogId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO support_bot.dialog (
                    id, owner_keycloak_id, creation_request_id, title, status, started_at, last_activity_at
                ) VALUES (?, 'legacy-owner', ?, 'Legacy escalation', 'ACTIVE', ?, ?)
                """, escalationDialogId, UUID.randomUUID(), Timestamp.from(startedAt), Timestamp.from(lastActivityAt));
        jdbc.update("""
                INSERT INTO support_bot.escalation (
                    id, dialog_id, source_message_id, reporter_keycloak_id,
                    status, priority, revision, created_at, updated_at
                ) VALUES (?, ?, ?, 'legacy-owner', 'FORMING', 'NORMAL', 1, ?, ?)
                """, escalationId, escalationDialogId, userMessageId, Timestamp.from(requestCreatedAt),
                Timestamp.from(requestUpdatedAt));
        jdbc.update("""
                INSERT INTO support_bot.message_source (message_id, chunk_id, rank, similarity, quote)
                VALUES (?, ?, 1, 0.9, 'Content')
                """, botMessageId, chunkId);
        return new LegacyRows(dialogId, userMessageId, botMessageId, documentId, versionId, chunkId,
                bugReportId, escalationId, startedAt, lastActivityAt, messageCreatedAt, documentCreatedAt,
                versionCreatedAt, activatedAt, requestCreatedAt, requestUpdatedAt, "# Document");
    }

    private void assertTimestamps(JdbcTemplate jdbc, String table, UUID id, Instant createdAt, Instant updatedAt) {
        assertEquals(createdAt, jdbc.queryForObject(
                "SELECT created_at FROM support_bot." + table + " WHERE id = ?", Timestamp.class, id).toInstant());
        assertEquals(updatedAt, jdbc.queryForObject(
                "SELECT updated_at FROM support_bot." + table + " WHERE id = ?", Timestamp.class, id).toInstant());
    }

    private record LegacyRows(
            UUID dialogId, UUID userMessageId, UUID botMessageId, UUID documentId, UUID versionId, UUID chunkId,
            UUID bugReportId, UUID escalationId, Instant startedAt, Instant lastActivityAt,
            Instant messageCreatedAt, Instant documentCreatedAt, Instant versionCreatedAt, Instant activatedAt,
            Instant requestCreatedAt, Instant requestUpdatedAt, String markdown) {
    }
}
