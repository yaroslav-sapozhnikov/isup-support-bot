package ru.erdc.isup.supportbot.knowledge.service;

import ru.erdc.isup.supportbot.common.enumeration.ErrorCode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import ru.erdc.isup.supportbot.ai.provider.AiProvider;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;
import ru.erdc.isup.supportbot.common.exception.KnowledgeValidationException;
import ru.erdc.isup.supportbot.knowledge.model.record.PreparedChunk;

/** Разбивает нормализованный LF Markdown и проверяет каждый полный вход выбранным token counter. */
@Component
public class MarkdownChunker {
    /** Целевой верхний предел токенов в чанке. */
    private static final int TARGET_TOKENS = 450;
    /** Приблизительный предел токенов в перекрытии соседних чанков. */
    private static final int OVERLAP_TOKENS = 80;
    /** Максимально допустимое число токенов в чанке и заголовке. */
    private static final int MAX_TOKENS = 500;
    /** Максимальное число чанков в одном документе. */
    private static final int MAX_CHUNKS = 1000;
    /** ATX-заголовок Markdown от первого до шестого уровня. */
    private static final Pattern HEADING = Pattern.compile("^(#{1,6})[\\t ]+(.+?)(?:[\\t ]+#+[\\t ]*)?$");
    /** Конец предложения перед пробельным символом или концом текста. */
    private static final Pattern SENTENCE_END = Pattern.compile("[.!?](?=\\s|$)");

    /** Возвращает непустые чанки с непрерывными индексами и фактическим token count. */
    public List<PreparedChunk> chunk(String normalizedMarkdown, AiProvider provider, Duration tokenTimeout) {
        List<Section> sections = parseSections(normalizedMarkdown);
        List<PreparedChunk> result = new ArrayList<>();
        for (Section section : sections) {
            if (section.content().isBlank()) {
                continue;
            }
            verifyTitle(section.title(), provider, tokenTimeout);
            packSection(section, provider, tokenTimeout, result);
        }
        if (result.isEmpty()) {
            throw new KnowledgeValidationException(ErrorCode.EMPTY_MARKDOWN);
        }
        return List.copyOf(result);
    }

    /**
     * Разбивает документ на разделы и составляет их заголовки из иерархии ATX-заголовков.
     * @param markdown Нормализованный Markdown-документ.
     * @return Разделы в порядке их следования в документе.
     */
    private List<Section> parseSections(String markdown) {
        if (markdown == null || markdown.isBlank()) {
            throw new KnowledgeValidationException(ErrorCode.EMPTY_MARKDOWN);
        }
        List<Section> sections = new ArrayList<>();
        TreeMap<Integer, String> hierarchy = new TreeMap<>();
        StringBuilder content = new StringBuilder();
        String title = null;
        for (String line : markdown.split("\n", -1)) {
            Matcher matcher = HEADING.matcher(line);
            if (matcher.matches()) {
                if (title == null && !content.toString().isBlank()) {
                    throw new KnowledgeValidationException(ErrorCode.MARKDOWN_STRUCTURE_INVALID);
                }
                if (title != null) {
                    sections.add(new Section(title, content.toString().strip()));
                }
                int level = matcher.group(1).length();
                hierarchy.tailMap(level, false).clear();
                hierarchy.put(level, matcher.group(2).strip());
                title = String.join(" → ", hierarchy.values());
                content.setLength(0);
            } else {
                if (title == null && !line.isBlank()) {
                    throw new KnowledgeValidationException(ErrorCode.MARKDOWN_STRUCTURE_INVALID);
                }
                content.append(line).append('\n');
            }
        }
        if (title == null) {
            throw new KnowledgeValidationException(ErrorCode.MARKDOWN_STRUCTURE_INVALID);
        }
        sections.add(new Section(title, content.toString().strip()));
        return sections;
    }

    /**
     * Проверяет, что заголовок вместе с разделителем содержимого укладывается в лимит токенов.
     * @param title Полный заголовок раздела с родительскими заголовками.
     * @param provider Поставщик точного подсчёта токенов.
     * @param timeout Оставшееся время вызова.
     */
    private void verifyTitle(String title, AiProvider provider, Duration timeout) {
        int count = provider.countTokens(title + "\n\n", timeout);
        if (count > MAX_TOKENS) {
            throw new KnowledgeValidationException(ErrorCode.SECTION_TITLE_TOO_LONG);
        }
    }

    /**
     * Упаковывает блоки раздела в чанки целевого размера с перекрытием соседних чанков.
     * @param section Раздел с полным заголовком и содержимым.
     * @param provider Поставщик точного подсчёта токенов.
     * @param timeout Оставшееся время вызова.
     * @param result Накопитель чанков всего документа.
     */
    private void packSection(Section section, AiProvider provider, Duration timeout,
                             List<PreparedChunk> result) {
        List<String> current = new ArrayList<>();
        int currentCount = -1;
        for (String atom : blocks(section.content())) {
            while (true) {
                List<String> candidate = new ArrayList<>(current);
                candidate.add(atom);
                int candidateCount = countCandidate(section.title(), candidate, provider, timeout);
                if (candidateCount <= TARGET_TOKENS || current.isEmpty() && candidateCount <= MAX_TOKENS) {
                    current.add(atom);
                    currentCount = candidateCount;
                    break;
                }
                if (current.isEmpty()) {
                    appendVerified(section.title(), List.of(atom), provider, timeout, result);
                    currentCount = -1;
                    break;
                }
                appendPrepared(section.title(), current, currentCount, result);
                current = overlap(current, section.title());
                currentCount = current.isEmpty() ? -1
                        : countCandidate(section.title(), current, provider, timeout);
            }
        }
        if (!current.isEmpty()) {
            appendPrepared(section.title(), current, currentCount, result);
        }
    }

    /**
     * Возвращает хвост предыдущего чанка, укладывающийся в приблизительный лимит перекрытия.
     * @param atoms Блоки предыдущего чанка.
     * @param title Заголовок, учитываемый при оценке размера.
     * @return Блоки перекрытия в исходном порядке.
     */
    private List<String> overlap(List<String> atoms, String title) {
        List<String> reversed = new ArrayList<>();
        for (int index = atoms.size() - 1; index >= 0; index--) {
            List<String> candidate = new ArrayList<>(reversed);
            candidate.addFirst(atoms.get(index));
            if (estimate(title, join(candidate)) > OVERLAP_TOKENS) {
                break;
            }
            reversed = candidate;
        }
        return reversed;
    }

    /**
     * Добавляет чанк после точного подсчёта токенов, рекурсивно деля слишком большое содержимое.
     * @param title Полный заголовок раздела.
     * @param atoms Блоки содержимого чанка.
     * @param provider Поставщик точного подсчёта токенов.
     * @param timeout Оставшееся время вызова.
     * @param result Накопитель чанков всего документа.
     */
    private void appendVerified(String title, List<String> atoms, AiProvider provider, Duration timeout,
                                List<PreparedChunk> result) {
        String content = join(atoms);
        if (content.isBlank()) {
            return;
        }
        String embeddingText = title + "\n\n" + content;
        int tokenCount = provider.countTokens(embeddingText, timeout);
        if (tokenCount < 1) {
            throw ProviderException.invalidResponse("Подсчёт токенов вернул неположительное значение");
        }
        if (tokenCount <= MAX_TOKENS) {
            appendPrepared(title, content, embeddingText, tokenCount, result);
            return;
        }
        if (content.codePointCount(0, content.length()) <= 1) {
            throw new KnowledgeValidationException(ErrorCode.SECTION_TITLE_TOO_LONG);
        }
        for (String part : splitOversized(content)) {
            if (!part.isBlank()) {
                appendVerified(title, List.of(part), provider, timeout, result);
            }
        }
    }

    /**
     * Подсчитывает токены полного текста кандидата.
     * @param title Полный заголовок раздела.
     * @param atoms Блоки содержимого кандидата.
     * @param provider Поставщик точного подсчёта токенов.
     * @param timeout Оставшееся время вызова.
     * @return Фактическое положительное число токенов.
     */
    private int countCandidate(String title, List<String> atoms, AiProvider provider, Duration timeout) {
        int count = provider.countTokens(title + "\n\n" + join(atoms), timeout);
        if (count < 1) {
            throw ProviderException.invalidResponse("Подсчёт токенов вернул неположительное значение");
        }
        return count;
    }

    /**
     * Добавляет проверенный чанк, формируя текст для эмбеддинга из заголовка и содержимого.
     * @param title Полный заголовок раздела.
     * @param atoms Блоки содержимого чанка.
     * @param tokenCount Фактическое число токенов полного текста.
     * @param result Накопитель чанков всего документа.
     */
    private void appendPrepared(String title, List<String> atoms, int tokenCount, List<PreparedChunk> result) {
        String content = join(atoms);
        appendPrepared(title, content, title + "\n\n" + content, tokenCount, result);
    }

    /**
     * Добавляет чанк с очередным индексом и проверяет общий лимит чанков документа.
     * @param title Полный заголовок раздела.
     * @param content Содержимое чанка без заголовка.
     * @param embeddingText Заголовок и содержимое для построения эмбеддинга.
     * @param tokenCount Фактическое число токенов полного текста.
     * @param result Накопитель чанков всего документа.
     */
    private void appendPrepared(String title, String content, String embeddingText, int tokenCount,
                                List<PreparedChunk> result) {
        result.add(new PreparedChunk(result.size(), title, content, embeddingText, tokenCount));
        if (result.size() > MAX_CHUNKS) {
            throw new KnowledgeValidationException(ErrorCode.TOO_MANY_CHUNKS);
        }
    }

    /**
     * Делит слишком большой текст по абзацам, предложениям либо пополам по кодовым точкам.
     * @param content Содержимое, превысившее лимит токенов.
     * @return Две части содержимого для повторной проверки.
     */
    private List<String> splitOversized(String content) {
        List<String> paragraphs = blocks(content);
        if (paragraphs.size() > 1) {
            return splitList(paragraphs, "\n\n");
        }
        List<String> sentences = sentences(content);
        if (sentences.size() > 1) {
            return splitList(sentences, "");
        }
        int midpoint = content.offsetByCodePoints(0, content.codePointCount(0, content.length()) / 2);
        return List.of(content.substring(0, midpoint), content.substring(midpoint));
    }

    /**
     * Объединяет половины списка в две части, сохраняя порядок элементов.
     * @param values Абзацы или предложения исходного текста.
     * @param separator Разделитель элементов внутри каждой части.
     * @return Первая и вторая половины в виде текста.
     */
    private List<String> splitList(List<String> values, String separator) {
        int midpoint = values.size() / 2;
        return List.of(String.join(separator, values.subList(0, midpoint)),
                String.join(separator, values.subList(midpoint, values.size())));
    }

    /**
     * Разбивает текст на предложения, сохраняя завершающие знаки и остаток текста.
     * @param content Исходное содержимое.
     * @return Предложения в исходном порядке либо весь текст одним элементом.
     */
    private List<String> sentences(String content) {
        List<String> result = new ArrayList<>();
        int start = 0;
        Matcher matcher = SENTENCE_END.matcher(content);
        while (matcher.find()) {
            result.add(content.substring(start, matcher.end()));
            start = matcher.end();
        }
        if (start < content.length()) {
            result.add(content.substring(start));
        }
        return result.size() > 1 ? result : List.of(content);
    }

    /**
     * Разбивает содержимое по пустым строкам, не разделяя fenced-блоки кода.
     * @param content Содержимое раздела без заголовка.
     * @return Непустые блоки в исходном порядке.
     */
    private List<String> blocks(String content) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean fenced = false;
        for (String line : content.split("\n", -1)) {
            String stripped = line.strip();
            if (stripped.startsWith("```") || stripped.startsWith("~~~")) {
                fenced = !fenced;
            }
            if (stripped.isEmpty() && !fenced) {
                addBlock(result, current);
            } else {
                current.append(line).append('\n');
            }
        }
        addBlock(result, current);
        return result;
    }

    /**
     * Переносит накопленный непустой блок в результат и очищает буфер.
     * @param result Накопитель блоков раздела.
     * @param current Буфер текущего блока.
     */
    private void addBlock(List<String> result, StringBuilder current) {
        String value = current.toString().strip();
        if (!value.isEmpty()) {
            result.add(value);
        }
        current.setLength(0);
    }

    /**
     * Оценивает размер перекрытия по числу кодовых точек без обращения к поставщику.
     * @param title Полный заголовок раздела.
     * @param content Содержимое кандидата в перекрытие.
     * @return Приблизительное число токенов.
     */
    private int estimate(String title, String content) {
        String value = title + "\n\n" + content;
        return value.codePointCount(0, value.length()) / 4 + 1;
    }

    /**
     * Объединяет блоки содержимого пустой строкой.
     * @param atoms Блоки содержимого чанка.
     * @return Содержимое чанка без заголовка.
     */
    private String join(List<String> atoms) {
        return String.join("\n\n", atoms);
    }

    /**
     * Заголовок и содержимое раздела Markdown.
     * @param title Заголовок раздела.
     * @param content Содержимое раздела.
     */
    private record Section(String title, String content) {
    }
}
