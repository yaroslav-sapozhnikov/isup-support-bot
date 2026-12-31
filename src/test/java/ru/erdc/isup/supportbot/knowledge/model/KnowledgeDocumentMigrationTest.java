package ru.erdc.isup.supportbot.knowledge.model;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import ru.erdc.isup.supportbot.AbstractIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class KnowledgeDocumentMigrationTest extends AbstractIntegrationTest {

    @Test
    void preservesVersionIdsChunksAndSourcesWhenFlatteningDocuments() throws Exception {
        String database = "legacy_flat_knowledge";
        try (Connection connection = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE " + database);
        }
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                POSTGRES.getJdbcUrl().replace("/support_bot", "/" + database),
                POSTGRES.getUsername(), POSTGRES.getPassword());
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA support_bot");
        }
        migrate(dataSource, "classpath:db/legacy-master.xml");
        migrate(dataSource, "classpath:db/changelog/changelog-1.4.xml");
        LegacyFixture fixture = insertLegacyRows(new JdbcTemplate(dataSource));

        migrate(dataSource, "classpath:db/master.xml");

        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        assertEquals(4, jdbc.queryForObject("SELECT COUNT(*) FROM support_bot.knowledge_document", Integer.class));
        assertDocument(jdbc, fixture.activeVersionId, "ACTIVE", fixture.activeChecksum);
        assertDocument(jdbc, fixture.supersededVersionId, "WITHDRAWN", fixture.supersededChecksum);
        assertDocument(jdbc, fixture.preparingVersionId, "PREPARING", fixture.preparingChecksum);
        assertDocument(jdbc, fixture.failedVersionId, "FAILED", fixture.failedChecksum);
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM support_bot.knowledge_document WHERE id = ?",
                Integer.class, fixture.parentDocumentId));
        assertEquals(fixture.chunkId, jdbc.queryForObject(
                "SELECT id FROM support_bot.knowledge_chunk WHERE document_id = ?", UUID.class, fixture.activeVersionId));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM support_bot.message_source WHERE message_id = ? AND chunk_id = ?",
                Integer.class, fixture.botMessageId, fixture.chunkId));
        assertEquals("[\"" + fixture.activeVersionId + "\"]", jdbc.queryForObject(
                "SELECT knowledge_document_ids::text FROM support_bot.message WHERE id = ?",
                String.class, fixture.botMessageId));
        assertEquals(0, jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables
                WHERE table_schema = 'support_bot' AND table_name = 'knowledge_version'
                """, Integer.class));
        assertEquals(0, jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = 'support_bot' AND table_name = 'knowledge_document'
                  AND column_name IN ('creation_request_id', 'processing_started_at', 'processing_token')
                """, Integer.class));
        assertThrows(DuplicateKeyException.class, () -> jdbc.update("""
                INSERT INTO support_bot.knowledge_document (
                    id, title, markdown, checksum, status, embedding_provider, embedding_model,
                    embedding_dimensions, created_by, created_at, updated_at, activated_at
                ) VALUES (?, 'Duplicate', '# Active', ?, 'ACTIVE', 'CLOUD_RU', 'model', 1024,
                          'owner', now(), now(), now())
                """, UUID.randomUUID(), fixture.activeChecksum));

        migrate(dataSource, "classpath:db/master.xml");
        assertEquals(4, jdbc.queryForObject("SELECT COUNT(*) FROM support_bot.knowledge_document", Integer.class));
    }

    private void assertDocument(JdbcTemplate jdbc, UUID id, String status, String checksum) {
        Map<String, Object> document = jdbc.queryForMap(
                "SELECT * FROM support_bot.knowledge_document WHERE id = ?", id);
        assertEquals(status, document.get("status"));
        assertEquals(checksum, document.get("checksum"));
        assertFalse(((String) document.get("markdown")).isBlank());
    }

    private LegacyFixture insertLegacyRows(JdbcTemplate jdbc) {
        UUID parentId = UUID.randomUUID();
        UUID activeId = UUID.randomUUID();
        UUID supersededId = UUID.randomUUID();
        UUID preparingId = UUID.randomUUID();
        UUID failedId = UUID.randomUUID();
        UUID chunkId = UUID.randomUUID();
        UUID dialogId = UUID.randomUUID();
        UUID userMessageId = UUID.randomUUID();
        UUID botMessageId = UUID.randomUUID();
        String activeChecksum = "a".repeat(64);
        String supersededChecksum = "b".repeat(64);
        String preparingChecksum = "c".repeat(64);
        String failedChecksum = "d".repeat(64);
        Instant createdAt = Instant.parse("2026-01-01T00:00:00Z");
        jdbc.update("""
                INSERT INTO support_bot.dialog (id, owner_keycloak_id, creation_request_id, title, status,
                                                started_at, last_activity_at, created_at, updated_at)
                VALUES (?, 'owner', ?, 'Dialog', 'ACTIVE', ?, ?, ?, ?)
                """, dialogId, UUID.randomUUID(), Timestamp.from(createdAt), Timestamp.from(createdAt),
                Timestamp.from(createdAt), Timestamp.from(createdAt));
        jdbc.update("""
                INSERT INTO support_bot.message (id, dialog_id, author, text, client_request_id, created_at,
                                                 simulated, updated_at)
                VALUES (?, ?, 'USER', 'Question', ?, ?, false, ?)
                """, userMessageId, dialogId, UUID.randomUUID(), Timestamp.from(createdAt), Timestamp.from(createdAt));
        jdbc.update("""
                INSERT INTO support_bot.message (id, dialog_id, author, text, answer_to_id, answer_type, created_at,
                                                 simulated, updated_at, knowledge_version_ids,
                                                 intent, confidence, action, chat_model,
                                                 prompt_bundle_version, prompt_bundle_checksum)
                VALUES (?, ?, 'BOT', 'Answer', ?, 'AI', ?, false, ?, CAST(? AS jsonb),
                        'CONSULTATION', 1.0, 'ANSWER', 'Cloud', 'm3-v1', ?)
                """, botMessageId, dialogId, userMessageId, Timestamp.from(createdAt), Timestamp.from(createdAt),
                "[\"" + activeId + "\"]", "0".repeat(64));
        insertParent(jdbc, parentId, createdAt);
        insertVersion(jdbc, activeId, parentId, 2, "ACTIVE", activeChecksum, "# Active", createdAt, null, null);
        insertVersion(jdbc, supersededId, parentId, 1, "SUPERSEDED", supersededChecksum, "# Old", createdAt, null, null);
        UUID preparingParent = UUID.randomUUID();
        insertParent(jdbc, preparingParent, createdAt);
        insertVersion(jdbc, preparingId, preparingParent, 1, "PREPARING", preparingChecksum, "# Preparing", createdAt,
                createdAt, UUID.randomUUID());
        UUID failedParent = UUID.randomUUID();
        insertParent(jdbc, failedParent, createdAt);
        insertVersion(jdbc, failedId, failedParent, 1, "FAILED", failedChecksum, "# Failed", createdAt, null, null);
        jdbc.update("""
                INSERT INTO support_bot.knowledge_chunk (id, version_id, chunk_index, section_title, content,
                                                         embedding_text, token_count, created_at, updated_at)
                VALUES (?, ?, 0, 'Section', 'Content', 'Content', 1, ?, ?)
                """, chunkId, activeId, Timestamp.from(createdAt), Timestamp.from(createdAt));
        jdbc.update("INSERT INTO support_bot.message_source (message_id, chunk_id, rank, similarity, quote) "
                + "VALUES (?, ?, 1, 0.9, 'Content')", botMessageId, chunkId);
        return new LegacyFixture(parentId, activeId, supersededId, preparingId, failedId, chunkId, botMessageId,
                activeChecksum, supersededChecksum, preparingChecksum, failedChecksum);
    }

    private void insertParent(JdbcTemplate jdbc, UUID id, Instant createdAt) {
        jdbc.update("""
                INSERT INTO support_bot.knowledge_document (id, creation_request_id, title, created_by,
                                                            created_at, updated_at)
                VALUES (?, ?, 'Document', 'owner', ?, ?)
                """, id, UUID.randomUUID(), Timestamp.from(createdAt), Timestamp.from(createdAt));
    }

    private void insertVersion(JdbcTemplate jdbc, UUID id, UUID parentId, int number, String status,
                               String checksum, String markdown, Instant createdAt, Instant processingStartedAt,
                               UUID processingToken) {
        jdbc.update("""
                INSERT INTO support_bot.knowledge_version (
                    id, document_id, version_number, markdown, checksum, status, embedding_provider,
                    embedding_model, embedding_dimensions, created_by, created_at, updated_at,
                    processing_started_at, processing_token, activated_at, failure_code
                ) VALUES (?, ?, ?, ?, ?, ?, 'CLOUD_RU', 'model', 1024, 'owner', ?, ?, ?, ?, ?, ?)
                """, id, parentId, number, markdown, checksum, status, Timestamp.from(createdAt),
                Timestamp.from(createdAt), processingStartedAt == null ? null : Timestamp.from(processingStartedAt),
                processingToken,
                status.equals("ACTIVE") || status.equals("SUPERSEDED") ? Timestamp.from(createdAt) : null,
                status.equals("FAILED") ? "PREPARATION_FAILED" : null);
    }

    private void migrate(DriverManagerDataSource dataSource, String changeLog) throws Exception {
        liquibase.integration.spring.SpringLiquibase liquibase = new liquibase.integration.spring.SpringLiquibase();
        liquibase.setDataSource(dataSource);
        liquibase.setChangeLog(changeLog);
        liquibase.setDefaultSchema("support_bot");
        liquibase.setLiquibaseSchema("support_bot");
        liquibase.afterPropertiesSet();
    }

    private record LegacyFixture(UUID parentDocumentId, UUID activeVersionId, UUID supersededVersionId,
                                 UUID preparingVersionId, UUID failedVersionId, UUID chunkId, UUID botMessageId,
                                 String activeChecksum, String supersededChecksum, String preparingChecksum,
                                 String failedChecksum) {
    }
}
