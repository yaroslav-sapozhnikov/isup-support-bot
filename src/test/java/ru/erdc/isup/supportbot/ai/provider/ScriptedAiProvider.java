package ru.erdc.isup.supportbot.ai.provider;


import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import ru.erdc.isup.supportbot.common.enumeration.Action;
import ru.erdc.isup.supportbot.common.enumeration.ClarificationResult;
import ru.erdc.isup.supportbot.common.enumeration.EmbeddingProvider;
import ru.erdc.isup.supportbot.common.enumeration.Intent;
import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;
import ru.erdc.isup.supportbot.common.enumeration.RefusalReason;
import ru.erdc.isup.supportbot.ai.model.record.AnswerRequest;
import ru.erdc.isup.supportbot.ai.model.record.AnswerResult;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationRequest;
import ru.erdc.isup.supportbot.ai.model.record.ClassificationResult;
import ru.erdc.isup.supportbot.ai.model.record.DraftRequest;
import ru.erdc.isup.supportbot.ai.model.record.DraftResult;
import ru.erdc.isup.supportbot.ai.model.record.ProviderDescriptor;
import ru.erdc.isup.supportbot.ai.model.record.RequestData;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;

/** Управляемый test-only провайдер с детерминированными ответами, ошибками и блокировками. */
public class ScriptedAiProvider implements AiProvider {
    private static final ProviderDescriptor DESCRIPTOR = new ProviderDescriptor(
            EmbeddingProvider.STUB, "Embeddings-2", 1024, "Stub");
    private static final String DEFAULT_QUESTION = "Уточните, пожалуйста, ваш вопрос по ИСУП.";

    private final Queue<Object> classifications = new ArrayDeque<>();
    private final Queue<Object> answers = new ArrayDeque<>();
    private final Queue<Object> drafts = new ArrayDeque<>();
    private final Queue<Object> tokenCounts = new ArrayDeque<>();
    private final Queue<Object> embeddingBatches = new ArrayDeque<>();
    private CountDownLatch classificationEntered;
    private CountDownLatch classificationRelease;
    private CountDownLatch draftEntered;
    private CountDownLatch draftRelease;
    private ClassificationRequest lastClassificationRequest;
    private AnswerRequest lastAnswerRequest;
    private DraftRequest lastDraftRequest;
    private int answerCalls;
    private int draftCalls;
    private int classificationCalls;
    private int tokenCountCalls;
    private int embeddingCalls;

    @Override
    public ProviderDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    public ClassificationResult classify(ClassificationRequest request, Duration timeout) {
        CountDownLatch entered;
        CountDownLatch release;
        synchronized (this) {
            classificationCalls++;
            lastClassificationRequest = request;
            entered = classificationEntered;
            release = classificationRelease;
            classificationEntered = null;
            classificationRelease = null;
        }
        await(entered, release);
        Object scripted = poll(classifications);
        if (scripted != null) {
            return result(scripted);
        }
        return new ClassificationResult(Intent.CLARIFICATION, BigDecimal.ONE, Action.ASK_CLARIFICATION,
                null, DEFAULT_QUESTION, ClarificationResult.NOT_APPLICABLE, null, "Stub");
    }

    @Override
    public AnswerResult answer(AnswerRequest request, Duration timeout) {
        synchronized (this) {
            lastAnswerRequest = request;
            answerCalls++;
        }
        Object scripted = poll(answers);
        if (scripted != null) {
            return result(scripted);
        }
        return new AnswerResult(Action.REFUSE, "Нет достаточного основания для ответа.", List.of(),
                RefusalReason.MODEL_NO_SUPPORT, "Stub");
    }

    @Override
    public DraftResult draft(DraftRequest request, Duration timeout) {
        CountDownLatch entered;
        CountDownLatch release;
        synchronized (this) {
            lastDraftRequest = request;
            draftCalls++;
            entered = draftEntered;
            release = draftRelease;
        }
        await(entered, release);
        Object scripted = poll(drafts);
        if (scripted != null) {
            return result(scripted);
        }
        return new DraftResult(new RequestData("Черновик", "Описание"), "Stub");
    }

    @Override
    public int countTokens(String text, Duration timeout) {
        synchronized (this) {
            tokenCountCalls++;
        }
        Object scripted = poll(tokenCounts);
        return scripted == null ? text.codePointCount(0, text.length()) : result(scripted);
    }

    @Override
    public List<float[]> embed(List<String> texts, Duration timeout) {
        synchronized (this) {
            embeddingCalls++;
        }
        Object scripted = poll(embeddingBatches);
        if (scripted != null) {
            return result(scripted);
        }
        return texts.stream().map(ScriptedAiProvider::defaultEmbedding).toList();
    }

    public synchronized void scriptClassification(ClassificationResult result) {
        classifications.add(result);
    }

    public synchronized void scriptClassificationError(ProviderErrorCode code) {
        classifications.add(new ProviderException(code));
    }

    public synchronized void scriptClassificationFailure(RuntimeException exception) {
        classifications.add(exception);
    }

    public synchronized void scriptAnswer(AnswerResult result) {
        answers.add(result);
    }

    public synchronized void scriptAnswerError(ProviderErrorCode code) {
        answers.add(new ProviderException(code));
    }

    public synchronized void scriptDraft(DraftResult result) {
        drafts.add(result);
    }

    public synchronized void scriptDraftError(ProviderErrorCode code) {
        drafts.add(new ProviderException(code));
    }

    public synchronized void scriptTokenCount(int count) {
        tokenCounts.add(count);
    }

    public synchronized void scriptTokenCountError(ProviderErrorCode code) {
        tokenCounts.add(new ProviderException(code));
    }

    public synchronized void scriptEmbeddings(List<float[]> vectors) {
        embeddingBatches.add(List.copyOf(vectors));
    }

    public synchronized void scriptEmbeddingError(ProviderErrorCode code) {
        embeddingBatches.add(new ProviderException(code));
    }

    public synchronized void blockClassification(CountDownLatch entered, CountDownLatch release) {
        classificationEntered = entered;
        classificationRelease = release;
    }

    public synchronized void blockDraft(CountDownLatch entered, CountDownLatch release) {
        draftEntered = entered;
        draftRelease = release;
    }

    public synchronized ClassificationRequest lastClassificationRequest() {
        return lastClassificationRequest;
    }

    public synchronized AnswerRequest lastAnswerRequest() {
        return lastAnswerRequest;
    }

    public synchronized int answerCalls() {
        return answerCalls;
    }

    public synchronized DraftRequest lastDraftRequest() {
        return lastDraftRequest;
    }

    public synchronized int draftCalls() {
        return draftCalls;
    }

    public synchronized int classificationCalls() {
        return classificationCalls;
    }

    public synchronized int tokenCountCalls() {
        return tokenCountCalls;
    }

    public synchronized int embeddingCalls() {
        return embeddingCalls;
    }

    public synchronized void reset() {
        classifications.clear();
        answers.clear();
        drafts.clear();
        tokenCounts.clear();
        embeddingBatches.clear();
        classificationEntered = null;
        classificationRelease = null;
        draftEntered = null;
        draftRelease = null;
        lastClassificationRequest = null;
        lastAnswerRequest = null;
        lastDraftRequest = null;
        answerCalls = 0;
        draftCalls = 0;
        classificationCalls = 0;
        tokenCountCalls = 0;
        embeddingCalls = 0;
    }

    private synchronized Object poll(Queue<Object> queue) {
        return queue.poll();
    }

    @SuppressWarnings("unchecked")
    private <T> T result(Object scripted) {
        if (scripted instanceof RuntimeException exception) {
            throw exception;
        }
        return (T) scripted;
    }

    private void await(CountDownLatch entered, CountDownLatch release) {
        if (entered == null) {
            return;
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("AI provider must be called outside a database transaction");
        }
        entered.countDown();
        try {
            release.await();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ProviderException(ProviderErrorCode.PROVIDER_UNAVAILABLE);
        }
    }

    private static float[] defaultEmbedding(String text) {
        float[] vector = new float[1024];
        int state = text.hashCode();
        for (int index = 0; index < vector.length; index++) {
            state = state * 1664525 + 1013904223;
            vector[index] = ((state >>> 8) & 0xffff) / 65536.0f - 0.5f;
        }
        vector[0] = 1.0f;
        return vector;
    }
}
