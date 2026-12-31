package ru.erdc.isup.supportbot.knowledge.service;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import ru.erdc.isup.supportbot.ai.provider.ScriptedAiProvider;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;
import ru.erdc.isup.supportbot.knowledge.model.record.KnowledgeSearchResult;
import ru.erdc.isup.supportbot.knowledge.repository.KnowledgeChunkRepository;
import ru.erdc.isup.supportbot.knowledge.repository.KnowledgeDocumentRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KnowledgeSearchServiceUnitTest {

    @Test
    void emptySnapshotSkipsExactSearch() {
        KnowledgeDocumentRepository documents = Mockito.mock(KnowledgeDocumentRepository.class);
        KnowledgeChunkRepository chunks = Mockito.mock(KnowledgeChunkRepository.class);
        TransactionTemplate transactionTemplate = Mockito.mock(TransactionTemplate.class);
        Mockito.when(transactionTemplate.execute(Mockito.any())).thenAnswer(invocation ->
                invocation.getArgument(0, TransactionCallback.class).doInTransaction(null));
        Mockito.when(documents.findActiveDocumentIds("STUB", "Embeddings-2")).thenReturn(List.of());
        KnowledgeSearchService service = new KnowledgeSearchService(documents, chunks, transactionTemplate,
                new ScriptedAiProvider(), new SupportBotProperties());

        KnowledgeSearchResult result = service.search("запрос", Duration.ofSeconds(2));

        assertTrue(result.snapshotDocumentIds().isEmpty());
        assertEquals(RefusalReason.NO_ACTIVE_KNOWLEDGE, result.refusalReason());
        Mockito.verify(chunks, Mockito.never()).exactSearch(Mockito.anyList(), Mockito.anyString(),
                Mockito.anyDouble(), Mockito.anyInt());
    }
}
