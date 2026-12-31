package ru.erdc.isup.supportbot.knowledge.repository.projection;

/** Сводка полноты чанков и векторов документа. */
public interface KnowledgeChunkStatisticsProjection {
    long getTotal();

    long getEmbedded();

    long getDistinctIndexes();

    Integer getMinIndex();

    Integer getMaxIndex();

    Boolean getValid();
}
