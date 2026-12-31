package ru.erdc.isup.supportbot.message.model;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import ru.erdc.isup.supportbot.AbstractIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DialogSimplificationMigrationTest extends AbstractIntegrationTest {

    @Test
    void removesSimulatedDialogsAndObsoleteColumnsWhileKeepingRealHistory() throws Exception {
        String database = "dialog_simplification";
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
        migrate(dataSource, "classpath:db/master-1.7.xml");
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        UUID retainedDialog = UUID.randomUUID();
        UUID removedDialog = UUID.randomUUID();
        UUID retainedBot = insertDialogWithHistory(jdbc, retainedDialog, "AI", false);
        UUID removedBot = insertDialogWithHistory(jdbc, removedDialog, "TEST", true);
        UUID chunkId = insertKnowledge(jdbc);
        insertDependencies(jdbc, retainedDialog, retainedBot, chunkId);
        insertDependencies(jdbc, removedDialog, removedBot, chunkId);

        migrate(dataSource, "classpath:db/master.xml");

        assertEquals(1, count(jdbc, "SELECT COUNT(*) FROM support_bot.dialog WHERE id = ?", retainedDialog));
        assertEquals(0, count(jdbc, "SELECT COUNT(*) FROM support_bot.dialog WHERE id = ?", removedDialog));
        assertEquals(2, count(jdbc, "SELECT COUNT(*) FROM support_bot.message WHERE dialog_id = ?", retainedDialog));
        assertEquals(0, count(jdbc, "SELECT COUNT(*) FROM support_bot.message WHERE dialog_id = ?", removedDialog));
        assertEquals(1, count(jdbc, "SELECT COUNT(*) FROM support_bot.request WHERE dialog_id = ?", retainedDialog));
        assertEquals(0, count(jdbc, "SELECT COUNT(*) FROM support_bot.request WHERE dialog_id = ?", removedDialog));
        assertEquals(1, count(jdbc, "SELECT COUNT(*) FROM support_bot.feedback WHERE message_id = ?", retainedBot));
        assertEquals(0, count(jdbc, "SELECT COUNT(*) FROM support_bot.feedback WHERE message_id = ?", removedBot));
        assertEquals(1, count(jdbc, "SELECT COUNT(*) FROM support_bot.message_source WHERE message_id = ?", retainedBot));
        assertEquals(0, count(jdbc, "SELECT COUNT(*) FROM support_bot.message_source WHERE message_id = ?", removedBot));
        assertEquals(0, count(jdbc, """
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = 'support_bot'
                  AND ((table_name = 'dialog' AND column_name LIKE 'processing_%')
                    OR (table_name = 'message' AND column_name IN ('client_request_id', 'simulated')))
                """));
        assertEquals(0, count(jdbc, """
                SELECT COUNT(*) FROM pg_constraint
                WHERE connamespace = 'support_bot'::regnamespace
                  AND (conname = 'ck_dialog_processing' OR conname = 'uq_message_dialog_request')
                """));

        migrate(dataSource, "classpath:db/master.xml");
        assertEquals(2, count(jdbc, "SELECT COUNT(*) FROM support_bot.message WHERE dialog_id = ?", retainedDialog));
    }

    private UUID insertDialogWithHistory(JdbcTemplate jdbc, UUID dialogId, String answerType, boolean simulated) {
        Instant now = Instant.parse("2026-12-01T08:00:00Z");
        UUID userId = UUID.randomUUID();
        UUID botId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO support_bot.dialog (
                    id, owner_keycloak_id, creation_request_id, title, status, started_at, last_activity_at,
                    created_at, updated_at
                ) VALUES (?, 'owner', ?, 'Диалог', 'ACTIVE', ?, ?, ?, ?)
                """, dialogId, UUID.randomUUID(), Timestamp.from(now), Timestamp.from(now),
                Timestamp.from(now), Timestamp.from(now));
        jdbc.update("""
                INSERT INTO support_bot.message (
                    id, dialog_id, author, text, client_request_id, created_at, updated_at, simulated
                ) VALUES (?, ?, 'USER', 'Вопрос', ?, ?, ?, false)
                """, userId, dialogId, UUID.randomUUID(), Timestamp.from(now), Timestamp.from(now));
        jdbc.update("""
                INSERT INTO support_bot.message (
                    id, dialog_id, author, text, answer_to_id, answer_type, created_at, updated_at, simulated,
                    intent, confidence, action, chat_model, prompt_bundle_version, prompt_bundle_checksum,
                    knowledge_document_ids
                ) VALUES (?, ?, 'BOT', 'Ответ', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)
                """, botId, dialogId, userId, answerType, Timestamp.from(now), Timestamp.from(now), simulated,
                simulated ? null : "CONSULTATION", simulated ? null : 1.0, simulated ? null : "ANSWER",
                simulated ? null : "Stub", simulated ? null : "m3-v1", simulated ? null : "0".repeat(64),
                simulated ? null : "[]");
        return botId;
    }

    private UUID insertKnowledge(JdbcTemplate jdbc) {
        UUID documentId = UUID.randomUUID();
        UUID chunkId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO support_bot.knowledge_document (
                    id, title, markdown, checksum, status, embedding_provider, embedding_model,
                    embedding_dimensions, created_by, created_at, updated_at, activated_at
                ) VALUES (?, 'Документ', '# Текст', ?, 'ACTIVE', 'CLOUD_RU', 'model', 1024,
                          'owner', NOW(), NOW(), NOW())
                """, documentId, UUID.randomUUID().toString().replace("-", "").repeat(2));
        jdbc.update("""
                INSERT INTO support_bot.knowledge_chunk (
                    id, document_id, chunk_index, section_title, content, embedding_text, token_count,
                    created_at, updated_at
                ) VALUES (?, ?, 0, 'Раздел', 'Текст', 'Текст', 1, NOW(), NOW())
                """, chunkId, documentId);
        return chunkId;
    }

    private void insertDependencies(JdbcTemplate jdbc, UUID dialogId, UUID botId, UUID chunkId) {
        UUID userId = jdbc.queryForObject(
                "SELECT id FROM support_bot.message WHERE dialog_id = ? AND author = 'USER'", UUID.class, dialogId);
        jdbc.update("""
                INSERT INTO support_bot.request (
                    id, request_type, dialog_id, source_message_id, reporter_keycloak_id,
                    status, priority, revision, title, description, created_at, updated_at
                ) VALUES (?, 'BUG_REPORT', ?, ?, 'owner', 'FORMING', 'NORMAL', 1, NULL, NULL, NOW(), NOW())
                """, UUID.randomUUID(), dialogId, userId);
        jdbc.update("INSERT INTO support_bot.feedback (message_id, keycloak_id, rating, created_at, updated_at) "
                + "VALUES (?, 'owner', 5, NOW(), NOW())", botId);
        jdbc.update("INSERT INTO support_bot.message_source (message_id, chunk_id, rank, similarity, quote) "
                + "VALUES (?, ?, 1, 0.9, 'Текст')", botId, chunkId);
    }

    private void migrate(DriverManagerDataSource dataSource, String changeLog) throws Exception {
        SpringLiquibase liquibase = new SpringLiquibase();
        liquibase.setDataSource(dataSource);
        liquibase.setChangeLog(changeLog);
        liquibase.setDefaultSchema("support_bot");
        liquibase.setLiquibaseSchema("support_bot");
        liquibase.afterPropertiesSet();
    }

    private int count(JdbcTemplate jdbc, String sql, Object... args) {
        Integer result = jdbc.queryForObject(sql, Integer.class, args);
        return result == null ? 0 : result;
    }
}
