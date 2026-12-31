package ru.erdc.isup.supportbot.knowledge.repository.projection;

import java.util.UUID;

/** Строка точного векторного поиска по фрагментам документов. */
public interface KnowledgeSearchCandidateProjection {
    UUID getId();

    UUID getDocumentId();

    String getSectionTitle();

    String getContent();

    Double getSimilarity();
}
