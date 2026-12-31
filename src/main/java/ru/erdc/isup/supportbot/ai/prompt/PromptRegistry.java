package ru.erdc.isup.supportbot.ai.prompt;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/** Загружает неизменяемый набор системных инструкций и его контрольную сумму. */
@Component
public class PromptRegistry {
    /** Загруженные промпты и их общая контрольная сумма. */
    private final PromptBundle bundle;

    /** Загружает пять prompt-ресурсов и вычисляет общий checksum набора. */
    public PromptRegistry(@Value("classpath:prompts/m3-v2/classification.md") Resource classification,
                          @Value("classpath:prompts/m3-v2/consultation-answer.md") Resource answer,
                          @Value("classpath:prompts/m3-v2/direct-answer.md") Resource directAnswer,
                          @Value("classpath:prompts/m3-v2/bug-report-draft.md") Resource bugReportDraft,
                          @Value("classpath:prompts/m3-v2/escalation-draft.md") Resource escalationDraft) {
        List<PromptContent> prompts = List.of(read(classification), read(answer), read(directAnswer),
                read(bugReportDraft), read(escalationDraft));
        String checksum = checksum(prompts);
        bundle = new PromptBundle("m3-v2", checksum, prompts.get(0).content(), prompts.get(1).content(),
                prompts.get(2).content(), prompts.get(3).content(), prompts.get(4).content());
    }

    /**
     * Возвращает актуальный набор prompt.
     */
    public PromptBundle bundle() {
        return bundle;
    }

    /**
     * Читает выбранную сущность.
     * @param resource Загружаемый ресурс.
     */
    private PromptContent read(Resource resource) {
        try {
            String content = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (content.isBlank()) {
                throw new IllegalStateException("Prompt-ресурс не должен быть пустым");
            }
            String filename = resource.getFilename();
            if (filename == null || filename.isBlank()) {
                throw new IllegalStateException("У prompt-ресурса должно быть имя файла");
            }
            return new PromptContent(filename, content);
        } catch (IOException exception) {
            throw new IllegalStateException("Не удалось прочитать prompt-ресурс", exception);
        }
    }

    /**
     * Вычисляет контрольную сумму содержимого.
     * @param prompts Prompt-ресурсы набора.
     */
    private String checksum(List<PromptContent> prompts) {
        MessageDigest bundleDigest = sha256();
        prompts.stream().sorted((left, right) -> left.filename().compareTo(right.filename())).forEach(prompt -> {
            bundleDigest.update(prompt.filename().getBytes(StandardCharsets.UTF_8));
            bundleDigest.update((byte) 0);
            bundleDigest.update(HexFormat.of().formatHex(sha256().digest(
                    prompt.content().getBytes(StandardCharsets.UTF_8))).getBytes(StandardCharsets.UTF_8));
            bundleDigest.update((byte) 0);
        });
        return HexFormat.of().formatHex(bundleDigest.digest());
    }

    /** Создаёт SHA-256 digest или сообщает о неподдерживаемой платформе. */
    private MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    /**
     * Имя и содержимое одного prompt-ресурса.
     * @param filename Имя prompt-файла.
     * @param content Содержимое prompt-файла.
     */
    private record PromptContent(String filename, String content) {
    }
}
