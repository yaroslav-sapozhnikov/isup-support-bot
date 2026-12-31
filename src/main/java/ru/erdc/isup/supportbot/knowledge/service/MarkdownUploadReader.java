package ru.erdc.isup.supportbot.knowledge.service;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import org.springframework.web.multipart.MultipartFile;
import ru.erdc.isup.supportbot.common.enumeration.ErrorCode;
import ru.erdc.isup.supportbot.common.exception.KnowledgeValidationException;
import ru.erdc.isup.supportbot.knowledge.model.record.MarkdownUpload;

/** Читает и нормализует загруженный Markdown-файл. */
public final class MarkdownUploadReader {
    private static final int MAX_FILE_BYTES = 1024 * 1024;

    private MarkdownUploadReader() {
    }

    /** Проверяет формат и размер файла, нормализует UTF-8 и вычисляет SHA-256. */
    public static MarkdownUpload read(MultipartFile file) {
        try {
            String filename = file == null ? null : file.getOriginalFilename();
            if (filename == null || !filename.toLowerCase(Locale.ROOT).endsWith(".md")) {
                throw new KnowledgeValidationException(ErrorCode.VALIDATION_ERROR);
            }
            byte[] bytes = file.getBytes();
            if (bytes.length == 0 || bytes.length > MAX_FILE_BYTES) {
                throw new KnowledgeValidationException(ErrorCode.VALIDATION_ERROR);
            }
            String markdown = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString()
                    .replace("\r\n", "\n").replace('\r', '\n');
            return new MarkdownUpload(markdown, sha256(markdown));
        } catch (IOException exception) {
            throw new KnowledgeValidationException(ErrorCode.VALIDATION_ERROR);
        }
    }

    private static String sha256(String markdown) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(markdown.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
