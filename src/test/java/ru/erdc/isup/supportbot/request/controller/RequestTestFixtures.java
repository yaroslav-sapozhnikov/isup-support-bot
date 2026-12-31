package ru.erdc.isup.supportbot.request.controller;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import ru.erdc.isup.supportbot.common.enumeration.RequestType;

final class RequestTestFixtures {
    private RequestTestFixtures() {
    }

    static void clean(JdbcTemplate jdbc, String owner) {
        jdbc.update("DELETE FROM support_bot.request WHERE reporter_keycloak_id = ?", owner);
        jdbc.update("DELETE FROM support_bot.message WHERE dialog_id IN "
                + "(SELECT id FROM support_bot.dialog WHERE owner_keycloak_id = ?)", owner);
        jdbc.update("DELETE FROM support_bot.dialog WHERE owner_keycloak_id = ?", owner);
    }

    static UUID dialog(JdbcTemplate jdbc, String owner, boolean closed) {
        UUID id = UUID.randomUUID();
        Instant now = Instant.parse("2026-01-01T08:00:00Z");
        jdbc.update("""
                INSERT INTO support_bot.dialog (
                    id, owner_keycloak_id, creation_request_id, title, status,
                    started_at, last_activity_at, closed_at, created_at, updated_at
                ) VALUES (?, ?, ?, 'Диалог', ?, ?, ?, ?, ?, ?)
                """, id, owner, UUID.randomUUID(), closed ? "CLOSED" : "ACTIVE",
                Timestamp.from(now), Timestamp.from(now), closed ? Timestamp.from(now) : null,
                Timestamp.from(now), Timestamp.from(now));
        return id;
    }

    static UUID messagePair(JdbcTemplate jdbc, UUID dialogId) {
        UUID userId = UUID.randomUUID();
        Instant now = Instant.parse("2026-01-01T08:01:00Z");
        jdbc.update("""
                INSERT INTO support_bot.message (
                    id, dialog_id, author, text, created_at, updated_at
                ) VALUES (?, ?, 'USER', 'Исходное сообщение', ?, ?)
                """, userId, dialogId, Timestamp.from(now), Timestamp.from(now));
        jdbc.update("""
                INSERT INTO support_bot.message (
                    id, dialog_id, author, text, answer_to_id, answer_type, created_at, updated_at,
                    intent, confidence, action, chat_model, prompt_bundle_version, prompt_bundle_checksum,
                    knowledge_document_ids
                ) VALUES (?, ?, 'BOT', 'Ответ', ?, 'AI', ?, ?, 'CONSULTATION', 1.0, 'ANSWER',
                          'Stub', 'm3-v1', ?, '[]')
                """, UUID.randomUUID(), dialogId, userId, Timestamp.from(now), Timestamp.from(now), "0".repeat(64));
        return userId;
    }

    static UUID request(JdbcTemplate jdbc, UUID dialogId, UUID sourceMessageId, String owner,
                        RequestType type, String title, String description) {
        UUID id = UUID.randomUUID();
        Instant now = Instant.parse("2026-01-01T08:02:00Z");
        jdbc.update("""
                INSERT INTO support_bot.request (
                    id, request_type, dialog_id, source_message_id, reporter_keycloak_id,
                    status, priority, revision, title, description, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, 'FORMING', 'NORMAL', 1, ?, ?, ?, ?)
                """, id, type.name(), dialogId, sourceMessageId, owner, title, description,
                Timestamp.from(now), Timestamp.from(now));
        return id;
    }
}
