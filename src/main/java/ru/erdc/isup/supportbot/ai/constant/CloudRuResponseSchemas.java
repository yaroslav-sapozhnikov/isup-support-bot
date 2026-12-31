package ru.erdc.isup.supportbot.ai.constant;

/** JSON Schema структурированных ответов Cloud.ru для сценариев бота. */
public final class CloudRuResponseSchemas {

    /** Схема классификации намерения и следующего действия. */
    public static final String CLASSIFICATION_SCHEMA = """
            {
              "type":"object",
              "properties":{
                "intent":{"type":"string","enum":["CONSULTATION","BUG_REPORT","ESCALATION","CLARIFICATION"]},
                "confidence":{"type":"number","minimum":0,"maximum":1},
                "action":{"type":"string","enum":["ANSWER","ASK_CLARIFICATION","DRAFT_BUG_REPORT","DRAFT_ESCALATION","REFUSE"]},
                "searchQuery":{"type":["string","null"]},
                "clarificationQuestion":{"type":["string","null"]},
                "clarificationResult":{"type":"string","enum":["RESOLVED","FAILED","NOT_APPLICABLE"]},
                "requestConfirmation":{"type":"string","enum":["CONFIRMED","REJECTED","UNCLEAR","NOT_APPLICABLE"]},
                "refusalReason":{"type":["string","null"],"enum":["NO_ACTIVE_KNOWLEDGE","LOW_SIMILARITY","MODEL_NO_SUPPORT","SOURCE_VALIDATION_FAILED","OUT_OF_SCOPE","PROMPT_LIMIT_EXCEEDED",null],"default":null,"description":"Required field. OUT_OF_SCOPE only for REFUSE, otherwise null. Never omit."}
              },
              "required":["intent","confidence","action","searchQuery","clarificationQuestion","clarificationResult","requestConfirmation","refusalReason"],
              "additionalProperties":true
            }
            """;

    /** Схема консультационного ответа с проверяемыми источниками. */
    public static final String ANSWER_SCHEMA = """
            {
              "type":"object",
              "properties":{
                "action":{"type":"string","enum":["ANSWER","ASK_CLARIFICATION","REFUSE"]},
                "answer":{"type":"string"},
                "sources":{"type":"array","items":{"type":"object","properties":{
                  "chunkId":{"type":"string","format":"uuid"},"quote":{"type":"string"}
                },"required":["chunkId","quote"],"additionalProperties":false}},
                "refusalReason":{"type":["string","null"],"enum":["NO_ACTIVE_KNOWLEDGE","LOW_SIMILARITY","MODEL_NO_SUPPORT","SOURCE_VALIDATION_FAILED","OUT_OF_SCOPE","PROMPT_LIMIT_EXCEEDED",null]}
              },
              "required":["action","answer","sources","refusalReason"],
              "additionalProperties":true
            }
            """;

    /** Схема однократной генерации заголовка и Markdown-описания обращения. */
    public static final String DRAFT_SCHEMA = """
            {
              "type":"object",
              "properties":{
                "title":{"type":"string","maxLength":200},
                "description":{"type":"string","maxLength":20000}
              },
              "required":["title","description"],"additionalProperties":false
            }
            """;

    private CloudRuResponseSchemas() {
    }
}
