package ru.erdc.isup.supportbot.knowledge.service;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import ru.erdc.isup.supportbot.knowledge.model.record.MarkdownUpload;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MarkdownUploadReaderTest {

    @Test
    void normalizesUtf8MarkdownAndComputesChecksum() {
        MockMultipartFile file = new MockMultipartFile("file", "instruction.md", "text/markdown",
                "# Раздел\r\n\r\nТекст\r".getBytes(StandardCharsets.UTF_8));

        MarkdownUpload upload = MarkdownUploadReader.read(file);

        assertEquals("# Раздел\n\nТекст\n", upload.markdown());
        assertEquals("124a48f1c75df60e8bc06b51132bde04c691a50ab6a2cf25f302fd333cb285f5", upload.checksum());
    }
}
