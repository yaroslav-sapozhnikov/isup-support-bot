package ru.erdc.isup.supportbot.knowledge.controller.open_api;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Примеры Knowledge API для OpenAPI. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class KnowledgeApiExamples {
    public static final String DOCUMENT_EXAMPLE = """
            {
              "documentId":"40000000-0000-4000-8000-000000000001",
              "title":"Учебная инструкция",
              "status":"ACTIVE",
              "checksum":"0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
              "embeddingProvider":"STUB",
              "embeddingModel":"Embeddings-2",
              "embeddingDimensions":1024,
              "chunkCount":1,
              "createdAt":"2026-12-17T10:00:00Z",
              "activatedAt":"2026-12-17T10:00:01Z",
              "withdrawnAt":null,
              "failureCode":null
            }
            """;

    public static final String CHUNK_EXAMPLE = """
            {
              "chunkId":"40000000-0000-4000-8000-000000000003",
              "documentId":"40000000-0000-4000-8000-000000000001",
              "documentTitle":"Учебная инструкция",
              "sectionTitle":"Отчёты",
              "content":"Пример учебного правила.",
              "status":"ACTIVE"
            }
            """;
}
