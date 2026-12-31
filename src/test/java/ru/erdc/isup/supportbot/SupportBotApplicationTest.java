package ru.erdc.isup.supportbot;



import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import ru.erdc.isup.supportbot.ai.client.CloudRuFeignClient;
import ru.erdc.isup.supportbot.ai.config.CloudRuFeignConfig;
import ru.erdc.isup.supportbot.ai.constant.CloudRuResponseSchemas;
import ru.erdc.isup.supportbot.ai.model.record.AnswerRequest;
import ru.erdc.isup.supportbot.ai.provider.AiProvider;
import ru.erdc.isup.supportbot.ai.provider.CloudRuAiProvider;
import ru.erdc.isup.supportbot.ai.provider.CloudRuRequestFactory;
import ru.erdc.isup.supportbot.ai.provider.CloudRuResponseMapper;
import ru.erdc.isup.supportbot.ai.provider.CloudRuTimeoutPolicy;
import ru.erdc.isup.supportbot.ai.provider.ScriptedAiProvider;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;
import ru.erdc.isup.supportbot.common.model.BaseEntity;
import ru.erdc.isup.supportbot.knowledge.model.KnowledgeChunk;
import ru.erdc.isup.supportbot.knowledge.model.KnowledgeDocument;
import ru.erdc.isup.supportbot.knowledge.model.record.KnowledgePreparation;
import ru.erdc.isup.supportbot.message.model.Dialog;
import ru.erdc.isup.supportbot.message.model.Feedback;
import ru.erdc.isup.supportbot.message.model.id.FeedbackId;
import ru.erdc.isup.supportbot.message.model.Message;
import ru.erdc.isup.supportbot.message.model.MessageSource;
import ru.erdc.isup.supportbot.message.model.id.MessageSourceId;
import ru.erdc.isup.supportbot.message.model.record.BotResponse;
import ru.erdc.isup.supportbot.request.enumeration.RequestStatus;
import ru.erdc.isup.supportbot.request.model.Request;
import ru.erdc.isup.supportbot.request.model.record.DraftGeneration;
import ru.erdc.isup.supportbot.security.config.SupportBotWebSecurityConfig;
import ru.erdc.isup.supportbot.security.dto.CurrentUserReadDto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
@DisplayName("Интеграционный тест приложения SupportBotApplication")
class SupportBotApplicationTest extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private Environment environment;

    @Autowired
    private AiProvider aiProvider;

    @Nested
    @DisplayName("Тест метода contextLoads")
    class ContextLoads {

        @Test
        @DisplayName("Доменные модели не содержат суффикс Entity и сохраняют составные ключи")
        void domainModelsUseNamesWithoutEntitySuffix() {
            assertEquals("Dialog", Dialog.class.getSimpleName());
            assertEquals("Message", Message.class.getSimpleName());
            assertEquals("Feedback", Feedback.class.getSimpleName());
            assertEquals("KnowledgeDocument", KnowledgeDocument.class.getSimpleName());
            assertEquals("KnowledgeChunk", KnowledgeChunk.class.getSimpleName());
            assertEquals("Request", Request.class.getSimpleName());
            assertEquals("MessageSource", MessageSource.class.getSimpleName());
            assertEquals("FeedbackId", FeedbackId.class.getSimpleName());
            assertEquals("MessageSourceId", MessageSourceId.class.getSimpleName());
            assertTrue(BaseEntity.class.isAssignableFrom(Dialog.class));
            assertTrue(BaseEntity.class.isAssignableFrom(Message.class));
            assertTrue(BaseEntity.class.isAssignableFrom(KnowledgeDocument.class));
            assertTrue(BaseEntity.class.isAssignableFrom(KnowledgeChunk.class));
            assertTrue(BaseEntity.class.isAssignableFrom(Request.class));
            assertFalse(BaseEntity.class.isAssignableFrom(Feedback.class));
            assertFalse(BaseEntity.class.isAssignableFrom(MessageSource.class));
        }

        @Test
        @DisplayName("Единая Request содержит тип, содержимое и регистрационные операции")
        void unifiedRequestContainsTypeContentAndRegistrationOperations() throws Exception {
            assertEquals(BaseEntity.class, Request.class.getSuperclass());
            for (String field : new String[]{"requestType", "dialogId", "sourceMessageId", "reporterKeycloakId",
                    "status", "priority", "revision", "title", "description", "number", "confirmedAt"}) {
                assertEquals(Request.class, Request.class.getDeclaredField(field).getDeclaringClass());
            }
            assertEquals(Request.class, Request.class.getDeclaredMethod(
                    "confirm", String.class, Instant.class).getDeclaringClass());
            assertEquals(Request.class, Request.class.getDeclaredMethod(
                    "changeStatus", RequestStatus.class).getDeclaringClass());
        }

        @Test
        @DisplayName("AI, security и records разделены по утверждённым доменным пакетам")
        void reviewPackagesSeparateInfrastructureAndRecords() {
            assertEquals("ru.erdc.isup.supportbot.ai.constant", CloudRuResponseSchemas.class.getPackageName());
            assertEquals("ru.erdc.isup.supportbot.security.config", SupportBotWebSecurityConfig.class.getPackageName());
            assertEquals("ru.erdc.isup.supportbot.ai.model.record", AnswerRequest.class.getPackageName());
            assertEquals("ru.erdc.isup.supportbot.knowledge.model.record", KnowledgePreparation.class.getPackageName());
            assertEquals("ru.erdc.isup.supportbot.message.model.record", BotResponse.class.getPackageName());
            assertEquals("ru.erdc.isup.supportbot.request.model.record", DraftGeneration.class.getPackageName());
            assertThrows(ClassNotFoundException.class,
                    () -> Class.forName("ru.erdc.isup.supportbot.common.ai.AiProvider"));
            assertThrows(ClassNotFoundException.class,
                    () -> Class.forName("ru.erdc.isup.supportbot.common.security.CurrentUserService"));
        }

        @Test
        @DisplayName("Тест метода contextLoads с результатом отключённых внешних интеграций")
        void givenTestProfile_whenContextLoads_thenExternalIntegrationsDisabled() {
            // given
            boolean expectedIntegrationEnabled = false;
            String expectedSystemToken = "test-system-token";

            // when
            Boolean configEnabled = environment.getProperty("spring.cloud.config.enabled", Boolean.class);
            Boolean discoveryEnabled = environment.getProperty("spring.cloud.discovery.enabled", Boolean.class);
            Boolean eurekaEnabled = environment.getProperty("eureka.client.enabled", Boolean.class);
            String systemToken = environment.getProperty("security.token.system");

            // then
            assertEquals(expectedIntegrationEnabled, configEnabled);
            assertEquals(expectedIntegrationEnabled, discoveryEnabled);
            assertEquals(expectedIntegrationEnabled, eurekaEnabled);
            assertEquals(expectedSystemToken, systemToken);
        }

        @Test
        @DisplayName("Тестовый профиль использует ScriptedAiProvider без Spring AI")
        void givenTestProfile_whenContextLoads_thenSpringAiIsAbsent() {
            assertNull(environment.getProperty("spring.ai.model.chat"));
            assertNull(environment.getProperty("spring.ai.model.embedding"));
            assertInstanceOf(ScriptedAiProvider.class, aiProvider);
        }

        @Test
        @DisplayName("Локальный профиль без AI-профиля выбирает Cloud")
        void givenLocalProfile_whenProviderContextLoads_thenCloudIsActive() {
            try (AnnotationConfigApplicationContext context = providerContext("local")) {
                assertInstanceOf(CloudRuAiProvider.class, context.getBean(AiProvider.class));
            }
        }

        @Test
        @DisplayName("Production не содержит Stub, GigaChat и legacyTestAnswer")
        void mainArtifactContainsOnlyCurrentProviderContract() throws Exception {
            assertThrows(ClassNotFoundException.class, () -> Class.forName(
                    "ru.erdc.isup.supportbot.ai.provider.StubAiProvider"));
            assertThrows(ClassNotFoundException.class, () -> Class.forName(
                    "ru.erdc.isup.supportbot.ai.provider.GigaChatAiProvider"));
            assertTrue(java.util.Arrays.stream(AiProvider.class.getMethods())
                    .noneMatch(method -> method.getName().equals("legacyTestAnswer")));
        }

        @Test
        @DisplayName("Исторические сообщения не требуют prompt-файлов m2")
        void historicalMessagesDoNotRequireM2PromptResources() {
            assertFalse(new ClassPathResource("prompts/m2-v1/classification.md").exists());
            assertFalse(new ClassPathResource("prompts/m2-v2/classification.md").exists());
        }

        @Test
        @DisplayName("Основная конфигурация использует отдельные Cloud-настройки")
        void givenApplicationYaml_whenLoaded_thenDirectCloudSettingsArePresent() throws Exception {
            var sources = new YamlPropertySourceLoader().load(
                    "application", new ClassPathResource("application.yml"));
            var source = sources.getFirst();

            assertEquals("${CLOUD_RU_BASE_URL:https://foundation-models.api.cloud.ru/v1}",
                    source.getProperty("support-bot.cloud-ru.base-url"));
            assertEquals("${CLOUD_RU_API_KEY}", source.getProperty("support-bot.cloud-ru.api-key"));
            assertEquals("${CLOUD_RU_CHAT_MODEL}", source.getProperty("support-bot.cloud-ru.chat-model"));
            assertEquals("ai-sage/Giga-Embeddings-instruct-480M",
                    source.getProperty("support-bot.cloud-ru.embedding-model"));
            assertNull(source.getProperty("spring.ai.model.chat"));
            assertNull(source.getProperty("spring.ai.model.embedding"));
        }

        private AnnotationConfigApplicationContext providerContext(String... profiles) {
            AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
            context.getEnvironment().setActiveProfiles(profiles);
            SupportBotProperties properties = new SupportBotProperties();
            properties.getCloudRu().setBaseUrl("http://127.0.0.1:1/v1");
            properties.getCloudRu().setApiKey("test-provider-key");
            properties.getCloudRu().setChatModel("Cloud-Chat-Test");
            properties.getCloudRu().setEmbeddingModel("ai-sage/Giga-Embeddings-instruct-480M");
            ObjectMapper objectMapper = new ObjectMapper();
            context.registerBean(SupportBotProperties.class, () -> properties);
            context.registerBean(ObjectMapper.class, () -> objectMapper);
            context.registerBean(CloudRuFeignClient.class,
                    () -> new CloudRuFeignConfig().cloudRuFeignClient(properties, objectMapper));
            context.register(CloudRuRequestFactory.class, CloudRuResponseMapper.class,
                    CloudRuTimeoutPolicy.class, CloudRuAiProvider.class);
            context.refresh();
            return context;
        }

        @Test
        @DisplayName("Локальный профиль сохраняет Config Server без Spring AI")
        void givenLocalYaml_whenLoaded_thenConfigServerRemainsWithoutSpringAi() throws Exception {
            var sources = new YamlPropertySourceLoader().load(
                    "application-local", new ClassPathResource("application-local.yml"));
            var source = sources.getFirst();

            assertNull(source.getProperty("spring.ai.model.chat"));
            assertNull(source.getProperty("spring.ai.model.embedding"));
            assertEquals("configserver:${CONFIG_SERVICE_URL:http://127.0.0.1:8761/config}",
                    source.getProperty("spring.config.import"));
        }

        @Test
        @DisplayName("Общий default оставляет базу знаний включённой")
        void givenTestProfile_whenKnowledgeEnabledPropertyRead_thenDefaultIsTrue() {
            assertEquals(Boolean.TRUE, environment.getProperty("support-bot.knowledge.enabled", Boolean.class));
        }

        @Test
        @DisplayName("Локальный профиль временно отключает базу знаний по D23")
        void givenLocalProfile_whenKnowledgeEnabledPropertyRead_thenOverrideIsFalse() throws Exception {
            var sources = new YamlPropertySourceLoader().load(
                    "application-local", new ClassPathResource("application-local.yml"));

            assertEquals(Boolean.FALSE, sources.get(0).getProperty("support-bot.knowledge.enabled"));
        }
    }

    @Nested
    @DisplayName("Тест метода migrate")
    class Migrate {

        @Test
        @DisplayName("BaseEntity добавляет NOT NULL timestamps без изменения составных ключей")
        void givenCurrentSchema_whenReadAuditColumns_thenTheyAreRequired() {
            Integer columns = jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = 'support_bot'
                      AND table_name IN (
                          'dialog', 'message', 'knowledge_document', 'knowledge_chunk', 'request'
                      )
                      AND column_name IN ('created_at', 'updated_at') AND is_nullable = 'NO'
                    """, Integer.class);
            assertEquals(10, columns);
        }

        @Test
        @DisplayName("Тест метода migrate с результатом использования схемы support_bot приложением и Liquibase")
        void givenEmptyDatabase_whenMigrate_thenApplicationAndLiquibaseUseSupportBotSchema() {
            // given
            String expectedSchema = "support_bot";

            // when
            String currentSchema = jdbcTemplate.queryForObject("SELECT current_schema()", String.class);
            Integer tableCount = jdbcTemplate.queryForObject(
                    """
                    SELECT COUNT(*)
                    FROM information_schema.tables
                    WHERE table_schema = ?
                      AND table_name IN ('databasechangelog', 'databasechangeloglock')
                    """,
                    Integer.class,
                    expectedSchema);

            // then
            assertEquals(expectedSchema, currentSchema);
            assertEquals(2, tableCount);
        }

        @Test
        @DisplayName("Тест метода migrate с результатом единственной записи changeset A01")
        void givenEmptyDatabase_whenMigrate_thenOnlyA01ChangesetIsRecorded() {
            // given
            String expectedChangesetId = "20261214-01";
            String expectedAuthor = "support-bot-public";

            // when
            Integer changesetCount = jdbcTemplate.queryForObject(
                    """
                    SELECT COUNT(*)
                    FROM support_bot.databasechangelog
                    WHERE id = ? AND author = ?
                    """,
                    Integer.class,
                    expectedChangesetId,
                    expectedAuthor);

            // then
            assertEquals(1, changesetCount);
        }

        @Test
        @DisplayName("Тест метода migrate с результатом установленного расширения vector")
        void givenEmptyDatabase_whenMigrate_thenVectorExtensionIsInstalled() {
            // given
            String extensionName = "vector";

            // when
            Integer extensionCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM pg_extension WHERE extname = ?",
                    Integer.class,
                    extensionName);

            // then
            assertEquals(1, extensionCount);
        }

        @Test
        @DisplayName("Тест метода migrate с результатом работающей функции vector_dims")
        void givenEmptyDatabase_whenMigrate_thenVectorDimensionsAreAvailable() {
            // given
            String vector = "[1,2,3]";

            // when
            Integer dimensions = jdbcTemplate.queryForObject(
                    "SELECT vector_dims(?::vector)", Integer.class, vector);

            // then
            assertEquals(3, dimensions);
        }

        @Test
        @DisplayName("Миграция M2 добавляет диалоговые AI-поля и векторную схему после Cloud probe")
        void givenEmptyDatabase_whenMigrate_thenM2DialogAndKnowledgeSchemaExists() {
            assertEquals(1, jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM support_bot.databasechangelog
                    WHERE id = '20261215-02' AND author = 'support-bot-public'
                    """, Integer.class));
            assertEquals(3, jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = 'support_bot' AND table_name = 'dialog'
                      AND column_name IN (
                        'scenario_intent', 'awaiting_clarification', 'clarification_failures'
                      )
                    """, Integer.class));
            assertEquals(9, jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = 'support_bot' AND table_name = 'message'
                      AND column_name IN (
                        'intent', 'confidence', 'action', 'chat_model',
                        'prompt_bundle_version', 'prompt_bundle_checksum',
                        'knowledge_document_ids', 'refusal_reason', 'error_code'
                      )
                    """, Integer.class));
            assertEquals(3, jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM information_schema.tables
                    WHERE table_schema = 'support_bot'
                      AND table_name IN ('knowledge_document', 'knowledge_chunk', 'message_source')
                    """, Integer.class));
            assertEquals(0, jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM pg_indexes
                    WHERE schemaname = 'support_bot'
                      AND (indexdef ILIKE '%USING hnsw%' OR indexdef ILIKE '%USING ivfflat%')
                    """, Integer.class));
        }

        @Test
        @DisplayName("Knowledge-миграция содержит vector(1024), частичные UNIQUE и составной PK источников")
        void givenEmptyDatabase_whenKnowledgeMigrate_thenVectorAndSourceConstraintsExist() {
            assertEquals(1, jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM support_bot.databasechangelog
                    WHERE id = '20261217-01' AND author = 'support-bot-public'
                    """, Integer.class));
            assertEquals("vector(1024)", jdbcTemplate.queryForObject("""
                    SELECT format_type(a.atttypid, a.atttypmod)
                    FROM pg_attribute a
                    WHERE a.attrelid = 'support_bot.knowledge_chunk'::regclass
                      AND a.attname = 'embedding' AND NOT a.attisdropped
                    """, String.class));
            assertEquals(1, jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM pg_indexes
                    WHERE schemaname = 'support_bot' AND tablename = 'knowledge_document'
                      AND indexname = 'knowledge_document_live_content_uq'
                      AND indexdef ILIKE '%UNIQUE%' AND indexdef ILIKE '%WHERE%PREPARING%ACTIVE%'
                    """, Integer.class));
            assertEquals(1, jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM pg_constraint
                    WHERE conrelid = 'support_bot.message_source'::regclass AND contype = 'p'
                      AND pg_get_constraintdef(oid) = 'PRIMARY KEY (message_id, chunk_id)'
                    """, Integer.class));
        }

        @Test
        @DisplayName("Миграции создают единые обращения, последовательности и оценки")
        void givenEmptyDatabase_whenMigrate_thenM3RequestAndFeedbackSchemaExists() {
            assertEquals(1, jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM support_bot.databasechangelog
                    WHERE id = '20261218-01' AND author = 'support-bot-public'
                    """, Integer.class));
            assertEquals(2, jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM information_schema.tables
                    WHERE table_schema = 'support_bot'
                      AND table_name IN ('request', 'feedback')
                    """, Integer.class));
            assertEquals(2, jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM information_schema.sequences
                    WHERE sequence_schema = 'support_bot'
                      AND sequence_name IN ('bug_report_number_seq', 'escalation_number_seq')
                    """, Integer.class));
            assertEquals(1, jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM pg_constraint
                    WHERE conrelid = 'support_bot.feedback'::regclass AND contype = 'p'
                      AND pg_get_constraintdef(oid) = 'PRIMARY KEY (message_id, keycloak_id)'
                    """, Integer.class));
        }

        @Test
        @DisplayName("Черновик баг-репорта допускает незаполненные поля без номера")
        void givenPartialBugDraft_whenInsert_thenFormingHasNoRegistrationData() {
            UUID dialogId = insertDialog();
            UUID sourceMessageId = insertUser(dialogId);

            UUID draftId = insertBugReport(dialogId, sourceMessageId, "FORMING", null, null, null);

            assertEquals(1, jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM support_bot.request
                    WHERE id = ? AND request_type = 'BUG_REPORT' AND status = 'FORMING' AND number IS NULL
                      AND confirmed_at IS NULL
                    """, Integer.class, draftId));
        }

        @Test
        @DisplayName("Диалог не может содержать два FORMING баг-репорта")
        void givenTwoBugDraftsInOneDialog_whenInsert_thenPartialUniqueRejectsSecond() {
            UUID dialogId = insertDialog();
            UUID sourceMessageId = insertUser(dialogId);
            insertBugReport(dialogId, sourceMessageId, "FORMING", null, null, null);

            assertThrows(DataIntegrityViolationException.class, () -> insertBugReport(
                    dialogId, sourceMessageId, "FORMING", null, null, null));
        }

        @Test
        @DisplayName("Подтверждённый баг-репорт требует содержимое и регистрационные данные")
        void givenPendingBugWithoutRequiredFields_whenInsert_thenCheckRejectsIt() {
            UUID dialogId = insertDialog();
            UUID sourceMessageId = insertUser(dialogId);

            assertThrows(DataIntegrityViolationException.class, () -> insertBugReport(
                    dialogId, sourceMessageId, "PENDING", null, null, null));
        }

        @Test
        @DisplayName("Оценка вне диапазона 1…5 отклоняется БД")
        void givenFeedbackOutsideRatingRange_whenInsert_thenCheckRejectsIt() {
            UUID dialogId = insertDialog();
            UUID userId = insertUser(dialogId);
            UUID botId = insertAiBot(dialogId, userId);

            assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update("""
                    INSERT INTO support_bot.feedback (
                        message_id, keycloak_id, rating, comment, created_at, updated_at
                    ) VALUES (?, 'm2-schema-owner', 0, NULL, ?, ?)
                    """, botId, Timestamp.from(Instant.now()), Timestamp.from(Instant.now())));
        }

        @Test
        @DisplayName("Один пользователь не может создать две оценки одного BOT-ответа")
        void givenDuplicateFeedback_whenInsert_thenPrimaryKeyRejectsIt() {
            UUID dialogId = insertDialog();
            UUID userId = insertUser(dialogId);
            UUID botId = insertAiBot(dialogId, userId);
            insertFeedback(botId, 1);

            assertThrows(DataIntegrityViolationException.class, () -> insertFeedback(botId, 5));
        }

        @Test
        @DisplayName("PREPARING и ACTIVE не могут дублировать checksum")
        void givenDuplicateLiveChecksum_whenInsert_thenPartialUniqueRejectsSecond() {
            insertKnowledgeDocument("ACTIVE", "1".repeat(64), Instant.now(), null, null);

            assertThrows(DataIntegrityViolationException.class, () -> insertKnowledgeDocument(
                    "PREPARING", "1".repeat(64), null, null, null));
        }

        @Test
        @DisplayName("WITHDRAWN требует withdrawnAt")
        void givenWithdrawnWithoutWithdrawnAt_whenInsert_thenStateInvariantRejectsIt() {
            assertThrows(DataIntegrityViolationException.class, () -> insertKnowledgeDocument(
                    "WITHDRAWN", "2".repeat(64), null, null, null));
        }

        @Test
        @DisplayName("FAILED требует безопасный failure code")
        void givenFailedWithoutFailureCode_whenInsert_thenStateInvariantRejectsIt() {
            assertThrows(DataIntegrityViolationException.class, () -> insertKnowledgeDocument(
                    "FAILED", "3".repeat(64), null, null, null));
        }

        @Test
        @DisplayName("ACTIVE требует activatedAt")
        void givenActiveWithoutActivatedAt_whenInsert_thenStateInvariantRejectsIt() {
            assertThrows(DataIntegrityViolationException.class, () -> insertKnowledgeDocument(
                    "ACTIVE", "4".repeat(64), null, null, null));
        }

        @Test
        @DisplayName("Схема сохраняет завершённую AI-пару и точность метаданных")
        void givenAiPair_whenInsert_thenMetadataAndPrecisionArePreserved() {
            UUID dialogId = insertDialog();
            UUID userId = insertUser(dialogId);
            jdbcTemplate.update("""
                    INSERT INTO support_bot.message (
                        id, dialog_id, author, text, answer_to_id, answer_type, created_at,
                        intent, confidence, action, chat_model,
                        prompt_bundle_version, prompt_bundle_checksum, knowledge_document_ids
                    ) VALUES (?, ?, 'BOT', 'Ответ', ?, 'AI', ?, 'CONSULTATION',
                        0.699, 'ANSWER', 'GigaChat-2-Max', 'm2-v2', ?, '[]'::jsonb)
                    """, UUID.randomUUID(), dialogId, userId, Timestamp.from(Instant.now()), "0".repeat(64));

            BigDecimal confidence = jdbcTemplate.queryForObject("""
                    SELECT confidence FROM support_bot.message WHERE answer_to_id = ?
                    """, BigDecimal.class, userId);
            assertEquals("0.6990", confidence.toPlainString());
            assertEquals("array", jdbcTemplate.queryForObject("""
                    SELECT jsonb_typeof(knowledge_document_ids) FROM support_bot.message WHERE answer_to_id = ?
                    """, String.class, userId));
        }

        @Test
        @DisplayName("USER не может содержать AI-метаданные")
        void givenUserWithAiFields_whenInsert_thenAuthorInvariantRejectsIt() {
            UUID dialogId = insertDialog();
            assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update("""
                    INSERT INTO support_bot.message (
                        id, dialog_id, author, text, created_at, intent
                    ) VALUES (?, ?, 'USER', 'Недопустимые AI-поля', ?, 'CONSULTATION')
                    """, UUID.randomUUID(), dialogId, Timestamp.from(Instant.now())));
        }

        @Test
        @DisplayName("BOT ERROR обязан содержать безопасный error_code")
        void givenErrorWithoutCode_whenInsert_thenOutcomeInvariantRejectsIt() {
            UUID dialogId = insertDialog();
            UUID userId = insertUser(dialogId);
            assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update("""
                    INSERT INTO support_bot.message (
                        id, dialog_id, author, text, answer_to_id, answer_type, created_at
                    ) VALUES (?, ?, 'BOT', 'Ошибка', ?, 'ERROR', ?)
                    """, UUID.randomUUID(), dialogId, userId, Timestamp.from(Instant.now())));
        }

        private UUID insertBugReport(UUID dialogId, UUID sourceMessageId, String status,
                                     String title, String description, String steps) {
            UUID id = UUID.randomUUID();
            Instant now = Instant.now();
            boolean forming = "FORMING".equals(status);
            jdbcTemplate.update("""
                    INSERT INTO support_bot.request (
                        id, request_type, dialog_id, source_message_id, reporter_keycloak_id,
                        status, priority, revision, title, description,
                        number, created_at, updated_at, confirmed_at
                    ) VALUES (?, 'BUG_REPORT', ?, ?, 'm2-schema-owner', ?, 'NORMAL', 1, ?, ?,
                        ?, ?, ?, ?)
                    """, id, dialogId, sourceMessageId, status, title, description,
                    forming ? null : "BUG-TEST", Timestamp.from(now), Timestamp.from(now),
                    forming ? null : Timestamp.from(now));
            return id;
        }

        private UUID insertAiBot(UUID dialogId, UUID userId) {
            UUID botId = UUID.randomUUID();
            jdbcTemplate.update("""
                    INSERT INTO support_bot.message (
                        id, dialog_id, author, text, answer_to_id, answer_type, created_at,
                        intent, confidence, action, chat_model,
                        prompt_bundle_version, prompt_bundle_checksum, knowledge_document_ids
                    ) VALUES (?, ?, 'BOT', 'Ответ', ?, 'AI', ?, 'CONSULTATION',
                        1.0, 'ANSWER', 'Stub', 'm2-v2', ?, '[]'::jsonb)
                    """, botId, dialogId, userId, Timestamp.from(Instant.now()), "0".repeat(64));
            return botId;
        }

        private void insertFeedback(UUID botId, int rating) {
            Instant now = Instant.now();
            jdbcTemplate.update("""
                    INSERT INTO support_bot.feedback (
                        message_id, keycloak_id, rating, comment, created_at, updated_at
                    ) VALUES (?, 'm2-schema-owner', ?, NULL, ?, ?)
                    """, botId, rating, Timestamp.from(now), Timestamp.from(now));
        }

        private UUID insertKnowledgeDocument(String status, String checksum, Instant activatedAt,
                                             Instant withdrawnAt, String failureCode) {
            UUID documentId = UUID.randomUUID();
            jdbcTemplate.update("""
                    INSERT INTO support_bot.knowledge_document (
                        id, title, markdown, checksum, status, embedding_provider, embedding_model,
                        embedding_dimensions, created_by, created_at, activated_at, withdrawn_at, failure_code
                    ) VALUES (?, 'Учебная инструкция', '# Раздел\n\nТекст', ?, ?, 'CLOUD_RU',
                        'ai-sage/Giga-Embeddings-instruct-480M', 1024, 'schema-test', ?, ?, ?, ?)
                    """, documentId, checksum, status, Timestamp.from(Instant.now()),
                    activatedAt == null ? null : Timestamp.from(activatedAt),
                    withdrawnAt == null ? null : Timestamp.from(withdrawnAt), failureCode);
            return documentId;
        }

        private UUID insertDialog() {
            UUID dialogId = UUID.randomUUID();
            Instant now = Instant.now();
            jdbcTemplate.update("""
                    INSERT INTO support_bot.dialog (
                        id, owner_keycloak_id, creation_request_id, title, status, started_at, last_activity_at
                    ) VALUES (?, 'm2-schema-owner', ?, 'M2', 'ACTIVE', ?, ?)
                    """, dialogId, UUID.randomUUID(), Timestamp.from(now), Timestamp.from(now));
            return dialogId;
        }

        private UUID insertUser(UUID dialogId) {
            UUID userId = UUID.randomUUID();
            jdbcTemplate.update("""
                    INSERT INTO support_bot.message (
                        id, dialog_id, author, text, created_at
                    ) VALUES (?, ?, 'USER', 'Вопрос', ?)
                    """, userId, dialogId, Timestamp.from(Instant.now()));
            return userId;
        }
    }

    @Nested
    @DisplayName("Тест метода health")
    class Health {

        @Test
        @DisplayName("Тест метода health с результатом UP без деталей подключения")
        void givenRunningApplication_whenHealth_thenStatusIsUpWithoutDetails() throws Exception {
            // given
            String healthPath = "/actuator/health";

            // when
            var response = mockMvc.perform(get(healthPath));

            // then
            response.andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UP"))
                    .andExpect(jsonPath("$.components").doesNotExist());
        }
    }

    @Nested
    @DisplayName("Тест метода apiDocs")
    class ApiDocs {

        @Test
        @DisplayName("Тест метода apiDocs с результатом документирования операции me")
        void givenRunningApplication_whenApiDocs_thenDocumentContainsMeOperation() throws Exception {
            // given
            String apiDocsPath = "/v3/api-docs";

            // when
            var response = mockMvc.perform(get(apiDocsPath));

            // then
            response.andExpect(status().isOk())
                    .andExpect(jsonPath("$.openapi").exists())
                    .andExpect(jsonPath("$.paths['/me'].get.responses['200'].content['*/*'].schema['$ref']")
                            .value("#/components/schemas/CurrentUserReadDto"))
                    .andExpect(jsonPath("$.paths['/me'].get.responses['401']").doesNotExist())
                    .andExpect(jsonPath("$.paths['/requests/{id}'].put.requestBody.content['application/json'].example").exists())
                    .andExpect(jsonPath("$.paths['/bug-reports/{id}']").doesNotExist())
                    .andExpect(jsonPath("$.paths['/escalations/{id}']").doesNotExist());
        }
    }

    @Nested
    @DisplayName("Тест метода swaggerUi")
    class SwaggerUi {

        @Test
        @DisplayName("Тест метода swaggerUi с результатом перенаправления на интерфейс")
        void givenDocumentationEnabled_whenSwaggerUi_thenRedirectsToIndex() throws Exception {
            // given
            String swaggerUiPath = "/swagger-ui.html";

            // when
            var response = mockMvc.perform(get(swaggerUiPath));

            // then
            response.andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/swagger-ui/index.html"));
        }

        @Test
        @DisplayName("Тест метода swaggerUi с результатом локального источника OpenAPI")
        void givenDocumentationEnabled_whenSwaggerUi_thenUsesLocalOpenApi() throws Exception {
            // given
            String swaggerConfigPath = "/v3/api-docs/swagger-config";

            // when
            var response = mockMvc.perform(get(swaggerConfigPath));

            // then
            response.andExpect(status().isOk())
                    .andExpect(jsonPath("$.url").value("/v3/api-docs"));
        }
    }
}
