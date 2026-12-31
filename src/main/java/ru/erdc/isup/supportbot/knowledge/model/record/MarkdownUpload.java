package ru.erdc.isup.supportbot.knowledge.model.record;

/** Нормализованный Markdown и его SHA-256. */
public record MarkdownUpload(String markdown, String checksum) {
}
