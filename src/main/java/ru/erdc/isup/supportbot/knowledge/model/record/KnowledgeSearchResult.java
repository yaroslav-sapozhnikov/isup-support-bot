package ru.erdc.isup.supportbot.knowledge.model.record;

import java.util.List;
import java.util.UUID;
import ru.erdc.isup.supportbot.ai.model.record.SearchCandidate;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;

/**
 * Снимок совместимых ACTIVE-документов и кандидаты точного поиска.
 * @param snapshotDocumentIds Снимок совместимых документов.
 * @param candidates Кандидаты поиска.
 * @param refusalReason Безопасная причина отказа.
 */
public record KnowledgeSearchResult(
        List<UUID> snapshotDocumentIds,
        List<SearchCandidate> candidates,
        RefusalReason refusalReason) {
}
