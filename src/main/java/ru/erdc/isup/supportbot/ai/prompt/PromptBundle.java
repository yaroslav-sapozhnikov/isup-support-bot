package ru.erdc.isup.supportbot.ai.prompt;

/**
 * Неизменяемый набор prompt-инструкций с версией и контрольной суммой.
 * @param version Версия ресурса.
 * @param checksum Контрольная сумма содержимого.
 * @param classificationPrompt Prompt классификации.
 * @param answerPrompt Prompt ответа по источникам.
 * @param directAnswerPrompt Prompt ответа без базы.
 * @param bugReportDraftPrompt Prompt баг-репорта.
 * @param escalationDraftPrompt Prompt обращения.
 */
public record PromptBundle(
        String version,
        String checksum,
        String classificationPrompt,
        String answerPrompt,
        String directAnswerPrompt,
        String bugReportDraftPrompt,
        String escalationDraftPrompt) {
}
