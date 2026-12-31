"use strict";

const demoCalls = [];

window.fetch = (path, options = {}) => {
    const call = {
        path,
        method: options.method || "GET",
        options,
        settled: false,
        resolve: null,
        reject: null
    };
    const promise = new Promise((resolve, reject) => {
        call.resolve = resolve;
        call.reject = reject;
    });
    demoCalls.push(call);
    if (options.signal) {
        options.signal.addEventListener("abort", () => {
            if (!call.settled) {
                call.settled = true;
                call.reject(new DOMException("Aborted", "AbortError"));
            }
        });
    }
    return promise;
};

function demoSummary(dialogId, title, status = "ACTIVE") {
    return {
        dialogId,
        title,
        status,
        startedAt: "2026-12-15T10:15:30.100Z",
        lastActivityAt: "2026-12-15T10:15:30.130Z",
        closedAt: status === "CLOSED" ? "2026-12-15T10:25:00.000Z" : null
    };
}

function demoMessage(id, key, author, text, answerToId = null, metadata = {}) {
    return Object.assign({
        id,
        author,
        text,
        createdAt: "2026-12-15T10:15:30.130Z",
        answerToId
    }, metadata);
}

function demoPair(key, text, suffix = "1") {
    return [
        demoMessage(`user-${suffix}`, key, "USER", text),
        demoMessage(`bot-${suffix}`, key, "BOT", "Тестовый ответ", `user-${suffix}`)
    ];
}

function demoSendResponse(dialogId, title, key, text, suffix = "1") {
    return {dialog: demoSummary(dialogId, title), messages: demoPair(key, text, suffix)};
}

function demoDetails(dialogId, title, messages, request = null) {
    return {dialog: demoSummary(dialogId, title), messages, request};
}

function demoClosedDetails(dialogId, title, messages, request = null) {
    return {dialog: demoSummary(dialogId, title, "CLOSED"), messages, request};
}

function demoRequest(id, dialogId, type = "BUG_REPORT", overrides = {}) {
    const confirmed = overrides.status && overrides.status !== "FORMING";
    return Object.assign({
        id,
        dialogId,
        type,
        status: "FORMING",
        priority: "NORMAL",
        sourceMessageId: `source-${id}`,
        revision: 1,
        number: null,
        createdAt: "2026-12-18T10:00:00Z",
        updatedAt: "2026-12-18T10:00:00Z",
        confirmedAt: null,
        title: type === "BUG_REPORT" ? "Сбой отчёта" : "Обращение специалисту",
        description: type === "BUG_REPORT"
            ? "## Описание\nОтчёт не открывается\n\n## Шаги\nОткрыть отчёт"
            : "## Обращение\nНужен специалист\n\n## Причина\nНужен доступ"
    }, overrides, {confirmedAt: confirmed ? "2026-12-18T10:05:00Z" : null});
}

function demoPending(path, method = "GET") {
    const call = demoCalls.find(candidate => !candidate.settled && candidate.path === path && candidate.method === method);
    demoAssert(call, `Нет ожидаемого ${method} ${path}`);
    return call;
}

function demoRespond(call, status, data) {
    demoAssert(call && !call.settled, "Ответ уже завершён или отсутствует");
    call.settled = true;
    call.resolve({
        status,
        text: () => Promise.resolve(data === null ? "" : JSON.stringify(data)),
        json: () => Promise.resolve(data)
    });
}

function demoReject(call) {
    demoAssert(call && !call.settled, "Сетевой сбой уже завершён или отсутствует");
    call.settled = true;
    call.reject(new TypeError("Network failure"));
}

async function demoFlush() {
    for (let i = 0; i < 8; i += 1) {
        await new Promise(resolve => setTimeout(resolve, 0));
    }
}

function demoAssert(condition, message) {
    if (!condition) {
        throw new Error(message);
    }
}

function demoClick(id) {
    document.getElementById(id).click();
}

function demoSubmit(id) {
    document.getElementById(id).dispatchEvent(new Event("submit", {bubbles: true, cancelable: true}));
}

function demoInput(id, value) {
    const element = document.getElementById(id);
    element.value = value;
    element.dispatchEvent(new Event("input", {bubbles: true}));
}

function demoSelect(title) {
    const button = Array.from(document.querySelectorAll(".dialog-item"))
        .find(candidate => candidate.querySelector(".dialog-item-title").textContent === title);
    demoAssert(button, `Диалог ${title} не найден в списке`);
    button.click();
}

async function demoLogin(dialogs) {
    demoInput("token-input", "fixture-token");
    demoSubmit("login-form");
    demoRespond(demoPending("/api/support-bot/me"), 200, {userId: "fixture-user"});
    await demoFlush();
    demoRespond(demoPending("/api/support-bot/dialogs"), 200, {dialogs});
    await demoFlush();
}

async function demoOpen(dialogId, title, messages, request = null) {
    demoSelect(title);
    demoRespond(demoPending(`/api/support-bot/dialogs/${dialogId}`), 200,
        demoDetails(dialogId, title, messages, request));
    await demoFlush();
}

function demoRequestCard(id) {
    return document.querySelector(`[data-request-id="${id}"]`);
}

async function demoRequestReload(dialogId, title, request) {
    await demoFlush();
    demoRespond(demoPending(`/api/support-bot/dialogs/${dialogId}`), 200,
        demoDetails(dialogId, title, demoPair("request-1", "Первый"), request));
    await demoFlush();
}

async function testLateCreateDoesNotChangeSelection() {
    await demoLogin([demoSummary("B", "Тема B")]);
    demoClick("new-dialog-button");
    demoInput("message-input", "Тема A");
    demoSubmit("message-form");
    const post = demoPending("/api/support-bot/dialogs", "POST");
    const requestId = JSON.parse(post.options.body).requestId;
    demoSelect("Тема B");
    demoClick("new-dialog-button");
    demoRespond(post, 200, demoSendResponse("A", "Тема A", requestId, "Тема A"));
    await demoFlush();
    demoRespond(demoPending("/api/support-bot/dialogs"), 200,
        {dialogs: [demoSummary("A", "Тема A"), demoSummary("B", "Тема B")]});
    await demoFlush();
    demoAssert(document.getElementById("dialog-title").textContent === "Новый диалог",
        "Поздний POST A сменил новый режим создания");
    demoAssert(!demoCalls.some(call => call.path === "/api/support-bot/dialogs/A" && call.method === "GET"),
        "После смены выбора запрошена история A");
}

async function testLateCloseErrorDoesNotLeak() {
    await demoLogin([demoSummary("A", "Тема A"), demoSummary("B", "Тема B")]);
    await demoOpen("A", "Тема A", demoPair("request-1", "Первый"));
    demoClick("close-dialog-button");
    const close = demoPending("/api/support-bot/dialogs/A/close", "POST");
    await demoOpen("B", "Тема B", demoPair("request-2", "Второй", "2"));
    demoRespond(close, 500, {code: "INTERNAL_ERROR"});
    await demoFlush();
    demoAssert(document.getElementById("operation-error").textContent === "",
        "Ошибка закрытия A отображена в B");
}

async function testLogoutDuringListDoesNotStartDetails() {
    await demoLogin([demoSummary("B", "Тема B")]);
    demoClick("new-dialog-button");
    demoInput("message-input", "Тема A");
    demoSubmit("message-form");
    const post = demoPending("/api/support-bot/dialogs", "POST");
    const requestId = JSON.parse(post.options.body).requestId;
    demoRespond(post, 200, demoSendResponse("A", "Тема A", requestId, "Тема A"));
    await demoFlush();
    demoPending("/api/support-bot/dialogs");
    demoClick("logout-button");
    await demoFlush();
    demoAssert(document.getElementById("chat-view").hidden, "После выхода виден чат");
    demoAssert(!demoCalls.some(call => call.path === "/api/support-bot/dialogs/A" && call.method === "GET"),
        "После выхода запрошена история A");
}

async function testPostPairSurvivesDetailsFailure() {
    await demoLogin([demoSummary("A", "Тема A")]);
    await demoOpen("A", "Тема A", demoPair("request-1", "Первый"));
    demoInput("message-input", "Второй");
    demoSubmit("message-form");
    const post = demoPending("/api/support-bot/dialogs/A/messages", "POST");
    demoRespond(post, 200, demoSendResponse("A", "Тема A", "request-2", "Второй", "2"));
    await demoFlush();
    demoRespond(demoPending("/api/support-bot/dialogs"), 200, {dialogs: [demoSummary("A", "Тема A")]});
    await demoFlush();
    demoReject(demoPending("/api/support-bot/dialogs/A"));
    await demoFlush();
    demoAssert(document.getElementById("messages").textContent.includes("Второй"),
        "Пара из успешного POST потеряна после сбоя GET");
    demoAssert(!document.getElementById("message-input").disabled,
        "После сбоя GET поле осталось заблокированным");
    demoClick("new-dialog-button");
    await demoOpen("A", "Тема A", [...demoPair("request-1", "Первый"), ...demoPair("request-2", "Второй", "2")]);
    demoAssert(document.querySelectorAll(".message").length === 4,
        "Повторное чтение удвоило пару");
}

async function testUnchangedFailureOffersOnlyRetry() {
    await demoLogin([demoSummary("A", "Тема A")]);
    await demoOpen("A", "Тема A", demoPair("request-1", "Первый"));
    demoInput("message-input", "Сетевой вопрос");
    demoSubmit("message-form");
    const first = demoPending("/api/support-bot/dialogs/A/messages", "POST");
    demoAssert(JSON.parse(first.options.body).requestId === undefined,
        "Обычное сообщение содержит удалённый requestId");
    demoReject(first);
    await demoFlush();
    demoAssert(!document.getElementById("retry-button").hidden, "Нет кнопки повтора");
    demoAssert(document.getElementById("send-button").disabled,
        "Для неизменённого текста доступна отправка с новым ключом");
    demoClick("retry-button");
    const repeated = demoPending("/api/support-bot/dialogs/A/messages", "POST");
    demoAssert(JSON.parse(repeated.options.body).text === "Сетевой вопрос",
        "Повтор изменил текст");
    demoAssert(JSON.parse(repeated.options.body).requestId === undefined,
        "Повтор обычного сообщения содержит requestId");
    demoRespond(repeated, 200, demoSendResponse("A", "Тема A", "request-2", "Сетевой вопрос", "2"));
    await demoFlush();
    demoRespond(demoPending("/api/support-bot/dialogs"), 200, {dialogs: [demoSummary("A", "Тема A")]});
    await demoFlush();
    demoRespond(demoPending("/api/support-bot/dialogs/A"), 200,
        demoDetails("A", "Тема A", [...demoPair("request-1", "Первый"), ...demoPair("request-2", "Сетевой вопрос", "2")]));
    await demoFlush();

    demoInput("message-input", "Ещё сбой");
    demoSubmit("message-form");
    demoReject(demoPending("/api/support-bot/dialogs/A/messages", "POST"));
    await demoFlush();
    demoInput("message-input", "Сознательно новый текст");
    demoAssert(!document.getElementById("send-button").disabled,
        "Изменение текста не разблокировало новую отправку");
    demoAssert(document.getElementById("retry-button").hidden,
        "После изменения текста остался повтор старого запроса");
}

async function testDirectAnswerModeLabel() {
    const requestId = "direct-request";
    const directPair = [
        demoMessage("direct-user", requestId, "USER", "Вопрос"),
        demoMessage("direct-bot", requestId, "BOT", "Ответ по общим знаниям", "direct-user", {
            answerType: "AI",
            action: "ANSWER",
            knowledgeDocumentIds: [],
            sources: []
        })
    ];
    await demoLogin([demoSummary("A", "Тема A")]);
    await demoOpen("A", "Тема A", directPair);
    demoAssert(document.querySelectorAll(".message-badge").length === 1,
        "Direct AI не получил ровно один ярлык");
    demoAssert(document.querySelector(".message-badge").textContent === "Без базы знаний",
        "Неверный текст ярлыка direct AI");
    demoAssert(document.querySelector(".message.bot .message-label").textContent === "Ответ ИИ",
        "Реальный ответ ошибочно помечен как имитатор");
    demoAssert(!demoCalls.some(call => call.path.includes("/knowledge/chunks/")),
        "Direct AI запросил фрагмент базы знаний");

    const refusalPair = [
        demoMessage("refusal-user", "refusal-request", "USER", "Другой вопрос"),
        demoMessage("refusal-bot", "refusal-request", "BOT", "Нет основания", "refusal-user", {
            answerType: "REFUSAL",
            action: "REFUSE",
            knowledgeDocumentIds: [],
            sources: []
        })
    ];
    const errorPair = [
        demoMessage("error-user", "error-request", "USER", "Ошибка"),
        demoMessage("error-bot", "error-request", "BOT", "Сервис недоступен", "error-user", {
            answerType: "ERROR",
            knowledgeDocumentIds: [],
            sources: []
        })
    ];
    const askPair = [
        demoMessage("ask-user", "ask-request", "USER", "Уточнение"),
        demoMessage("ask-bot", "ask-request", "BOT", "Что уточнить?", "ask-user", {
            answerType: "AI", action: "ASK_CLARIFICATION", knowledgeDocumentIds: [], sources: []
        })
    ];
    const draftPair = [
        demoMessage("draft-user", "draft-request", "USER", "Нужен человек"),
        demoMessage("draft-bot", "draft-request", "BOT", "Эскалация", "draft-user", {
            answerType: "AI", action: "DRAFT_ESCALATION", knowledgeDocumentIds: [], sources: []
        })
    ];
    demoClick("new-dialog-button");
    await demoOpen("A", "Тема A", [...directPair, ...refusalPair, ...errorPair, ...askPair, ...draftPair]);
    demoAssert(document.querySelectorAll(".message-badge").length === 1,
        "Ярлык режима без базы присвоен не только direct AI + ANSWER");
}

function demoErrorPair(key, text, suffix = "error") {
    return [
        demoMessage(`user-${suffix}`, key, "USER", text),
        demoMessage(`bot-${suffix}`, key, "BOT", "Сервис консультации временно недоступен", `user-${suffix}`, {
            answerType: "ERROR",
            knowledgeDocumentIds: [],
            sources: []
        })
    ];
}

async function demoResolveConfirmedReload(dialogId, title, messages) {
    demoRespond(demoPending("/api/support-bot/dialogs"), 200, {dialogs: [demoSummary(dialogId, title)]});
    await demoFlush();
    demoRespond(demoPending(`/api/support-bot/dialogs/${dialogId}`), 200,
        demoDetails(dialogId, title, messages));
    await demoFlush();
}

async function demoResolveSuccessfulSend(dialogId, title, messages) {
    await demoFlush();
    demoRespond(demoPending("/api/support-bot/dialogs"), 200, {dialogs: [demoSummary(dialogId, title)]});
    await demoFlush();
    demoRespond(demoPending(`/api/support-bot/dialogs/${dialogId}`), 200,
        demoDetails(dialogId, title, messages));
    await demoFlush();
}

async function testConfirmedProviderErrorReloadsAndOffersNewRequest() {
    await demoLogin([demoSummary("A", "Тема A")]);
    const initial = demoPair("request-1", "Первый");
    await demoOpen("A", "Тема A", initial);
    demoInput("message-input", "Вопрос провайдера");
    demoSubmit("message-form");
    const post = demoPending("/api/support-bot/dialogs/A/messages", "POST");
    demoAssert(JSON.parse(post.options.body).requestId === undefined,
        "Обычная отправка содержит requestId");
    const saved = [...initial, ...demoErrorPair("provider", "Вопрос провайдера", "provider")];
    demoRespond(post, 503, {code: "PROVIDER_UNAVAILABLE", dialogId: "A"});
    await demoFlush();
    await demoResolveConfirmedReload("A", "Тема A", saved);

    demoAssert(document.getElementById("messages").textContent.includes("Сервис консультации временно недоступен"),
        "Подтверждённый BOT ERROR не показан");
    demoAssert(!document.getElementById("retry-button").hidden, "Нет повтора сохранённого исхода");
    demoAssert(!document.getElementById("new-request-button").hidden, "Нет явного нового запроса");

    demoClick("retry-button");
    const retry = demoPending("/api/support-bot/dialogs/A/messages", "POST");
    demoAssert(JSON.parse(retry.options.body).text === "Вопрос провайдера", "Retry изменил текст");
    demoRespond(retry, 503, {code: "PROVIDER_UNAVAILABLE", dialogId: "A"});
    const retrySaved = [...saved, ...demoErrorPair("provider-retry", "Вопрос провайдера", "provider-retry")];
    await demoFlush();
    await demoResolveConfirmedReload("A", "Тема A", retrySaved);
    demoAssert(document.querySelectorAll(".message").length === 6,
        "Повтор обычной ошибки не создал новую пару");

    demoClick("new-request-button");
    const explicitNew = demoPending("/api/support-bot/dialogs/A/messages", "POST");
    demoAssert(JSON.parse(explicitNew.options.body).text === "Вопрос провайдера",
        "Явный новый запрос изменил текст");
    demoRespond(explicitNew, 200, demoSendResponse("A", "Тема A", "new", "Вопрос провайдера", "new"));
    await demoResolveSuccessfulSend("A", "Тема A", [...retrySaved, ...demoPair("new", "Вопрос провайдера", "new")]);
}

async function testConfirmedProviderErrorOnCreationUsesReturnedDialog() {
    await demoLogin([]);
    demoInput("message-input", "Первый вопрос");
    demoSubmit("message-form");
    const post = demoPending("/api/support-bot/dialogs", "POST");
    const requestId = JSON.parse(post.options.body).requestId;
    const saved = demoErrorPair(requestId, "Первый вопрос", "created-error");
    demoRespond(post, 502, {code: "PROVIDER_INVALID_RESPONSE", dialogId: "A"});
    await demoFlush();
    await demoResolveConfirmedReload("A", "Тема A", saved);

    demoAssert(document.getElementById("dialog-title").textContent === "Тема A",
        "Подтверждённая первая отправка не открыла возвращённый диалог");

    demoClick("retry-button");
    const retryCreation = demoPending("/api/support-bot/dialogs", "POST");
    demoAssert(JSON.parse(retryCreation.options.body).requestId === requestId,
        "Retry создания изменил requestId");
    demoRespond(retryCreation, 502, {code: "PROVIDER_INVALID_RESPONSE", dialogId: "A"});
    await demoFlush();
    await demoResolveConfirmedReload("A", "Тема A", saved);
    demoAssert(!demoCalls.some(call => !call.settled && call.path === "/api/support-bot/dialogs/A/messages"),
        "Retry создания ушёл в обычные сообщения");
    demoAssert(document.querySelectorAll(".message").length === 2,
        "Идемпотентный retry создания изменил пару");

    demoClick("new-request-button");
    const explicitNew = demoPending("/api/support-bot/dialogs/A/messages", "POST");
    demoAssert(JSON.parse(explicitNew.options.body).requestId === undefined,
        "Новый запрос в созданном диалоге содержит requestId");
    demoAssert(!demoCalls.some(call => !call.settled && call.path === "/api/support-bot/dialogs" && call.method === "POST"),
        "После подтверждённой ошибки создаётся второй диалог");
    demoRespond(explicitNew, 200, demoSendResponse("A", "Тема A", "after-error", "Первый вопрос", "after-error"));
    await demoResolveSuccessfulSend("A", "Тема A", [...saved, ...demoPair("after-error", "Первый вопрос", "after-error")]);
}

async function testUnknownAndBusyOutcomesAllowRetryWithoutRequestId() {
    await demoLogin([demoSummary("A", "Тема A")]);
    const initial = demoPair("request-1", "Первый");
    await demoOpen("A", "Тема A", initial);
    demoInput("message-input", "Неизвестный исход");
    demoSubmit("message-form");
    const first = demoPending("/api/support-bot/dialogs/A/messages", "POST");
    demoRespond(first, 502, {code: "GATEWAY_UNAVAILABLE"});
    await demoFlush();
    demoAssert(!document.getElementById("retry-button").hidden, "Неизвестный исход потерял retry");
    demoAssert(document.getElementById("new-request-button").hidden, "Неизвестный исход предлагает отдельную отправку");
    demoAssert(!demoCalls.some(call => !call.settled && call.path === "/api/support-bot/dialogs/A"),
        "Неизвестный исход выдумал подтверждённую историю");

    demoClick("retry-button");
    const mismatched = demoPending("/api/support-bot/dialogs/A/messages", "POST");
    demoRespond(mismatched, 503, {code: "PROVIDER_UNAVAILABLE", dialogId: "B"});
    await demoFlush();
    demoAssert(document.getElementById("new-request-button").hidden, "Чужой dialogId подтвердил ошибку");

    demoClick("retry-button");
    const busy = demoPending("/api/support-bot/dialogs/A/messages", "POST");
    demoRespond(busy, 409, {code: "DIALOG_BUSY", dialogId: "A"});
    await demoFlush();
    demoAssert(!document.getElementById("refresh-dialog-button").hidden, "DIALOG_BUSY не предлагает обновить историю");
    demoClick("refresh-dialog-button");
    demoRespond(demoPending("/api/support-bot/dialogs/A"), 200, demoDetails("A", "Тема A", initial));
    await demoFlush();

    demoClick("retry-button");
    demoRespond(demoPending("/api/support-bot/dialogs/A/messages", "POST"), 409,
        {code: "DIALOG_BUSY", dialogId: "A"});
    await demoFlush();
    demoClick("retry-button");
    const successful = demoPending("/api/support-bot/dialogs/A/messages", "POST");
    demoRespond(successful, 200, demoSendResponse("A", "Тема A", "resolved", "Неизвестный исход", "resolved"));
    await demoResolveSuccessfulSend("A", "Тема A", [...initial, ...demoPair("resolved", "Неизвестный исход", "resolved")]);

    const bodies = demoCalls.filter(call => call.method === "POST" && call.path === "/api/support-bot/dialogs/A/messages")
        .map(call => JSON.parse(call.options.body));
    demoAssert(bodies.every(value => value.text === "Неизвестный исход" && value.requestId === undefined),
        "Retry изменил текст или добавил requestId");
}

function demoRagPair() {
    return [
        demoMessage("rag-user", "rag-request", "USER", "Какой срок?"),
        demoMessage("rag-bot", "rag-request", "BOT", "До пятого дня", "rag-user", {
            answerType: "AI",
            action: "ANSWER",
            knowledgeDocumentIds: ["document-1"],
            sources: [{
                chunkId: "chunk-1",
                rank: 1,
                similarity: 0.91,
                quote: "до пятого рабочего дня",
                documentId: "document-1",
                documentTitle: "Учебная инструкция",
                sectionTitle: "Отчёты → Ежемесячный"
            }]
        })
    ];
}

async function testSourcesAndAuthorizedChunkViewer() {
    await demoLogin([demoSummary("A", "Тема A")]);
    await demoOpen("A", "Тема A", demoRagPair());
    demoAssert(document.querySelector(".message-badge") === null,
        "RAG-ответ получил ярлык режима без базы");
    demoAssert(document.querySelector(".source-card").textContent.includes("Отчёты → Ежемесячный"),
        "Источник не содержит путь раздела");
    demoAssert(document.querySelector(".source-card").textContent.includes("Учебная инструкция"),
        "Источник не содержит название документа");
    demoAssert(document.querySelector(".source-card").textContent.includes("document-1"),
        "Источник не содержит исходный documentId");
    demoAssert(document.querySelector(".source-card").textContent.includes("до пятого рабочего дня"),
        "Источник не содержит дословную цитату");

    document.querySelector(".source-open").click();
    const chunkCall = demoPending("/api/support-bot/knowledge/chunks/chunk-1");
    demoAssert(chunkCall.options.headers.Authorization === "Bearer fixture-token",
        "Chunk fetch не получил текущий Bearer");
    demoRespond(chunkCall, 200, {
        chunkId: "chunk-1",
        documentTitle: "Учебная инструкция",
        documentId: "document-1",
        sectionTitle: "Отчёты → Ежемесячный",
        content: "<b>Текст исходного раздела</b>",
        status: "WITHDRAWN"
    });
    await demoFlush();
    const viewer = document.getElementById("chunk-viewer");
    demoAssert(viewer.textContent.includes("<b>Текст исходного раздела</b>"),
        "Chunk content не отображается как текст");
    demoAssert(viewer.querySelector("b") === null, "Chunk content вставлен как HTML");
    demoAssert(viewer.textContent.includes("WITHDRAWN"), "Не показано состояние исходного документа");
    demoAssert(document.querySelector(".source-card").textContent.includes("document-1"),
        "Обновление документа подменило старую карточку источника");
}

async function testKnowledgeListUsesAuthorizedApi() {
    await demoLogin([]);
    const listCall = demoPending("/api/support-bot/admin/knowledge/documents");
    demoAssert(listCall.options.headers.Authorization === "Bearer fixture-token",
        "Список базы знаний запрошен без текущего Bearer");
    demoRespond(listCall, 200, {
        documents: [{
            documentId: "document-active",
            title: "<b>Инструкция</b>",
            status: "ACTIVE",
            checksum: "checksum-2",
            embeddingProvider: "CLOUD_RU",
            embeddingModel: "ai-sage/Giga-Embeddings-instruct-480M",
            embeddingDimensions: 1024,
            chunkCount: 4,
            createdAt: "2026-12-18T10:00:00Z",
            activatedAt: "2026-12-18T10:01:00Z",
            withdrawnAt: null,
            failureCode: null
        }, {
            documentId: "document-withdrawn",
            title: "Прежняя редакция",
            status: "WITHDRAWN",
            checksum: "checksum-1",
            embeddingProvider: "CLOUD_RU",
            embeddingModel: "ai-sage/Giga-Embeddings-instruct-480M",
            embeddingDimensions: 1024,
            chunkCount: 3,
            createdAt: "2026-12-17T10:00:00Z",
            activatedAt: "2026-12-17T10:01:00Z",
            withdrawnAt: "2026-12-18T09:00:00Z",
            failureCode: null
        }]
    });
    await demoFlush();
    const list = document.getElementById("knowledge-list");
    demoAssert(list.textContent.includes("<b>Инструкция</b>"), "Название документа не отображается");
    demoAssert(list.querySelector("b") === null, "Название документа вставлено как HTML");
    demoAssert(list.textContent.includes("ACTIVE"), "Не отображается статус ACTIVE");
    demoAssert(list.textContent.includes("4 фрагментов"), "Не отображается число фрагментов");
    demoAssert(list.textContent.includes("WITHDRAWN"), "Не отображается статус WITHDRAWN");
    demoAssert(list.querySelectorAll(".knowledge-withdraw").length === 1,
        "Отозванный документ сохранил кнопку отзыва");
}

async function testKnowledgeUploadUsesMultipartAndRefreshes() {
    await demoLogin([]);
    demoRespond(demoPending("/api/support-bot/admin/knowledge/documents"), 200, {documents: []});
    await demoFlush();

    const fileInput = document.getElementById("knowledge-file");
    demoAssert(fileInput, "Отсутствует выбор Markdown-файла");
    const file = new File(["# Мои задачи\n"], "Мои задачи - ИСУП.md", {type: "text/markdown"});
    const files = new DataTransfer();
    files.items.add(file);
    fileInput.files = files.files;
    fileInput.dispatchEvent(new Event("change", {bubbles: true}));
    demoAssert(document.getElementById("knowledge-title").value === "Мои задачи - ИСУП",
        "Название не заполнено из имени файла");

    demoSubmit("knowledge-upload-form");
    const upload = demoPending("/api/support-bot/admin/knowledge/documents", "POST");
    demoAssert(upload.options.body instanceof FormData, "Файл не отправлен как FormData");
    demoAssert(upload.options.headers.Authorization === "Bearer fixture-token",
        "Загрузка не получила текущий Bearer");
    demoAssert(upload.options.headers["Content-Type"] === undefined,
        "Multipart Content-Type задан вручную без boundary");
    demoAssert(upload.options.body.get("title") === "Мои задачи - ИСУП", "Неверный title");
    demoAssert(upload.options.body.get("file") === file, "В FormData отсутствует исходный файл");
    demoAssert(upload.options.body.get("requestId") === null, "Multipart содержит удалённый requestId");
    demoAssert(document.getElementById("knowledge-upload-button").disabled,
        "Кнопка загрузки не заблокирована");
    demoSubmit("knowledge-upload-form");
    demoAssert(demoCalls.filter(call => !call.settled && call.method === "POST"
        && call.path === "/api/support-bot/admin/knowledge/documents").length === 1,
    "Повторный submit создал второй POST");

    demoRespond(upload, 200, {
        documentId: "document-1",
        title: "Мои задачи - ИСУП",
        status: "ACTIVE",
        checksum: "checksum-1",
        embeddingProvider: "CLOUD_RU",
        embeddingModel: "ai-sage/Giga-Embeddings-instruct-480M",
        embeddingDimensions: 1024,
        chunkCount: 1,
        createdAt: "2026-12-18T10:00:00Z",
        activatedAt: "2026-12-18T10:01:00Z",
        withdrawnAt: null,
        failureCode: null
    });
    await demoFlush();
    demoAssert(fileInput.files.length === 0, "После успеха не очищен выбор файла");
    demoAssert(document.getElementById("knowledge-status").textContent.includes("ACTIVE"),
        "Не показан результат активации");
    demoAssert(!document.getElementById("knowledge-upload-button").disabled,
        "После успеха кнопка осталась заблокированной");
    const refreshed = demoPending("/api/support-bot/admin/knowledge/documents");
    demoRespond(refreshed, 200, {documents: [{
        documentId: "document-1",
        title: "Мои задачи - ИСУП",
        status: "ACTIVE",
        checksum: "checksum-1",
        embeddingProvider: "CLOUD_RU",
        embeddingModel: "ai-sage/Giga-Embeddings-instruct-480M",
        embeddingDimensions: 1024,
        chunkCount: 1,
        createdAt: "2026-12-18T10:00:00Z",
        activatedAt: "2026-12-18T10:01:00Z",
        withdrawnAt: null,
        failureCode: null
    }]});
    await demoFlush();
    demoAssert(document.getElementById("knowledge-list").textContent.includes("Мои задачи - ИСУП"),
        "После загрузки список не обновлён");
}

async function testKnowledgeWithdrawUsesDocumentIdAndRefreshes() {
    await demoLogin([]);
    demoRespond(demoPending("/api/support-bot/admin/knowledge/documents"), 200, {documents: [{
        documentId: "document-active",
        title: "Инструкция",
        status: "ACTIVE",
        checksum: "checksum-1",
        embeddingProvider: "CLOUD_RU",
        embeddingModel: "model",
        embeddingDimensions: 1024,
        chunkCount: 2,
        createdAt: "2026-12-17T10:00:00Z",
        activatedAt: "2026-12-17T10:01:00Z",
        withdrawnAt: null,
        failureCode: null
    }]});
    await demoFlush();

    const button = document.querySelector(".knowledge-withdraw");
    button.click();
    button.click();
    const withdrawal = demoPending("/api/support-bot/admin/knowledge/documents/document-active/withdraw", "POST");
    demoAssert(demoCalls.filter(call => !call.settled && call.method === "POST"
        && call.path.endsWith("/withdraw")).length === 1, "Двойной клик создал второй отзыв");
    demoRespond(withdrawal, 200, {
        documentId: "document-active",
        title: "Инструкция",
        status: "WITHDRAWN",
        checksum: "checksum-1",
        embeddingProvider: "CLOUD_RU",
        embeddingModel: "model",
        embeddingDimensions: 1024,
        chunkCount: 2,
        createdAt: "2026-12-17T10:00:00Z",
        activatedAt: "2026-12-17T10:01:00Z",
        withdrawnAt: "2026-12-18T10:00:00Z",
        failureCode: null
    });
    await demoFlush();
    demoRespond(demoPending("/api/support-bot/admin/knowledge/documents"), 200, {documents: [{
        documentId: "document-active",
        title: "Инструкция",
        status: "WITHDRAWN",
        checksum: "checksum-1",
        embeddingProvider: "CLOUD_RU",
        embeddingModel: "model",
        embeddingDimensions: 1024,
        chunkCount: 2,
        createdAt: "2026-12-17T10:00:00Z",
        activatedAt: "2026-12-17T10:01:00Z",
        withdrawnAt: "2026-12-18T10:00:00Z",
        failureCode: null
    }]});
    await demoFlush();
    demoAssert(document.getElementById("knowledge-status").textContent.includes("WITHDRAWN"),
        "Ручной отзыв не показал новый статус");
    demoAssert(document.querySelector(".knowledge-withdraw") === null,
        "После отзыва осталась активная кнопка");
}

async function testKnowledgeUploadRequiresFile() {
    await demoLogin([]);
    demoRespond(demoPending("/api/support-bot/admin/knowledge/documents"), 200, {documents: []});
    await demoFlush();
    demoSubmit("knowledge-upload-form");
    await demoFlush();
    demoAssert(document.getElementById("knowledge-error").textContent.includes("Выберите Markdown-файл"),
        "Пустая форма не показала локальную ошибку");
    demoAssert(!demoCalls.some(call => call.method === "POST"
        && call.path === "/api/support-bot/admin/knowledge/documents"),
    "Пустая форма отправила HTTP-запрос");
}

async function testKnowledgeUploadFailureKeepsRetryContext() {
    await demoLogin([]);
    demoRespond(demoPending("/api/support-bot/admin/knowledge/documents"), 200, {documents: [{
        documentId: "document-existing",
        title: "Прежняя инструкция",
        status: "ACTIVE",
        checksum: "checksum-existing",
        embeddingProvider: "CLOUD_RU",
        embeddingModel: "ai-sage/Giga-Embeddings-instruct-480M",
        embeddingDimensions: 1024,
        chunkCount: 2,
        createdAt: "2026-12-17T10:00:00Z",
        activatedAt: "2026-12-17T10:01:00Z",
        withdrawnAt: null,
        failureCode: null
    }]});
    await demoFlush();
    const fileInput = document.getElementById("knowledge-file");
    const file = new File(["# Ошибка сети\n"], "network.md", {type: "text/markdown"});
    const files = new DataTransfer();
    files.items.add(file);
    fileInput.files = files.files;
    fileInput.dispatchEvent(new Event("change", {bubbles: true}));

    demoSubmit("knowledge-upload-form");
    const first = demoPending("/api/support-bot/admin/knowledge/documents", "POST");
    const title = first.options.body.get("title");
    demoReject(first);
    await demoFlush();
    demoAssert(document.getElementById("knowledge-error").textContent.includes("Сервис недоступен"),
        "Сетевой сбой не объяснён пользователю");
    demoAssert(document.getElementById("knowledge-status").textContent === "",
        "После сетевого сбоя остался статус загрузки");
    demoAssert(!document.getElementById("knowledge-upload-button").disabled,
        "После сетевого сбоя кнопка заблокирована");
    demoAssert(document.getElementById("knowledge-list").textContent.includes("Прежняя инструкция"),
        "Сбой загрузки удалил прежний список");

    demoSubmit("knowledge-upload-form");
    const retry = demoPending("/api/support-bot/admin/knowledge/documents", "POST");
    demoAssert(retry.options.body.get("title") === title && retry.options.body.get("requestId") === null,
        "Повтор после неопределённого исхода изменил контекст загрузки");
    demoRespond(retry, 503, {code: "PROVIDER_UNAVAILABLE"});
    await demoFlush();
    demoAssert(document.getElementById("knowledge-error").textContent.includes("Документ не загружен"),
        "HTTP 503 не показал ошибку загрузки");
    demoAssert(document.getElementById("knowledge-status").textContent === "",
        "После HTTP 503 остался статус загрузки");
    demoSubmit("knowledge-upload-form");
    const after503 = demoPending("/api/support-bot/admin/knowledge/documents", "POST");
    demoAssert(after503.options.body.get("title") === title && after503.options.body.get("requestId") === null,
        "Повтор после HTTP 503 изменил контекст загрузки");
}

async function testKnowledgeUploadIsCancelledOnLogout() {
    await demoLogin([]);
    demoRespond(demoPending("/api/support-bot/admin/knowledge/documents"), 200, {documents: []});
    await demoFlush();
    const fileInput = document.getElementById("knowledge-file");
    const files = new DataTransfer();
    files.items.add(new File(["# Выход\n"], "logout.md", {type: "text/markdown"}));
    fileInput.files = files.files;
    fileInput.dispatchEvent(new Event("change", {bubbles: true}));
    demoSubmit("knowledge-upload-form");
    const upload = demoPending("/api/support-bot/admin/knowledge/documents", "POST");
    demoClick("logout-button");
    await demoFlush();
    demoAssert(upload.settled, "Выход не отменил активную загрузку");
    demoAssert(document.getElementById("chat-view").hidden, "После выхода виден демочат");
    demoAssert(document.getElementById("knowledge-list").textContent === "",
        "После выхода остался список документов");
    demoAssert(document.getElementById("knowledge-status").textContent === "",
        "После выхода остался статус загрузки");
    demoAssert(fileInput.files.length === 0, "После выхода остался выбранный файл");
}

async function testRefusalAndDraftsHaveNoSourceControls() {
    const pairs = [
        demoMessage("refusal-user", "refusal-request", "USER", "Нет правила"),
        demoMessage("refusal-bot", "refusal-request", "BOT", "Нет основания", "refusal-user", {
            answerType: "REFUSAL", action: "REFUSE", knowledgeDocumentIds: ["version-1"], sources: []
        }),
        demoMessage("bug-user", "bug-request", "USER", "Дефект"),
        demoMessage("bug-bot", "bug-request", "BOT", "Черновик дефекта", "bug-user", {
            answerType: "AI", action: "DRAFT_BUG_REPORT", knowledgeDocumentIds: [], sources: []
        }),
        demoMessage("escalation-user", "escalation-request", "USER", "Нужен специалист"),
        demoMessage("escalation-bot", "escalation-request", "BOT", "Черновик эскалации", "escalation-user", {
            answerType: "AI", action: "DRAFT_ESCALATION", knowledgeDocumentIds: [], sources: []
        })
    ];
    await demoLogin([demoSummary("A", "Тема A")]);
    await demoOpen("A", "Тема A", pairs);
    demoAssert(document.querySelector(".source-open") === null,
        "REFUSAL/DRAFT получили кнопку источника");
}

async function testOfferConfirmationClosesMessagesButAllowsDraftEdit() {
    const offerPair = [
        demoMessage("offer-user", "offer-request", "USER", "Дефект"),
        demoMessage("offer-bot", "offer-request", "BOT", "После согласия переписка будет закрыта",
            "offer-user", {answerType: "AI", action: "OFFER_BUG_REPORT", knowledgeDocumentIds: [], sources: []})
    ];
    await demoLogin([demoSummary("A", "Тема A")]);
    await demoOpen("A", "Тема A", offerPair);
    demoAssert(document.querySelector(".request-card") === null, "OFFER уже создал карточку");
    demoAssert(!document.getElementById("message-form").hidden, "OFFER закрыл переписку до согласия");

    demoInput("message-input", "Да, оформляй");
    demoSubmit("message-form");
    const confirmation = demoPending("/api/support-bot/dialogs/A/messages", "POST");
    const created = demoSendResponse("A", "Тема A", "confirm-request", "Да, оформляй", "confirm");
    created.dialog = demoSummary("A", "Тема A", "CLOSED");
    created.messages[1].action = "DRAFT_BUG_REPORT";
    created.messages[1].text = "Черновик создан";
    const draft = demoRequest("bug-1", "A");
    demoRespond(confirmation, 200, created);
    await demoFlush();
    demoRespond(demoPending("/api/support-bot/dialogs"), 200,
        {dialogs: [demoSummary("A", "Тема A", "CLOSED")]});
    await demoFlush();
    demoRespond(demoPending("/api/support-bot/dialogs/A"), 200,
        demoClosedDetails("A", "Тема A", [...offerPair, ...created.messages], draft));
    await demoFlush();

    demoAssert(document.getElementById("message-form").hidden, "CONFIRMED не закрыл переписку");
    const card = demoRequestCard("bug-1");
    demoAssert(card, "CONFIRMED не создал FORMING в закрытом диалоге");
    const editor = card.querySelector('[data-field="description"]');
    editor.value = "Ручное описание после закрытия";
    editor.dispatchEvent(new Event("input", {bubbles: true}));
    card.querySelector(".request-save").click();
    const save = demoPending("/api/support-bot/requests/bug-1", "PUT");
    demoAssert(JSON.parse(save.options.body).description === "Ручное описание после закрытия",
        "Правка CLOSED+FORMING не отправлена");
    const saved = demoRequest("bug-1", "A", "BUG_REPORT", {
        revision: 2, description: "Ручное описание после закрытия"
    });
    demoRespond(save, 200, saved);
    await demoFlush();
    demoRespond(demoPending("/api/support-bot/dialogs/A"), 200,
        demoClosedDetails("A", "Тема A", [...offerPair, ...created.messages], saved));
    await demoFlush();
    demoAssert(demoRequestCard("bug-1").querySelector('[data-field="description"]').value
        === "Ручное описание после закрытия", "Reload потерял ручное описание");
    demoAssert(demoRequestCard("bug-1").querySelector(".request-save"), "CLOSED запретил сохранение FORMING");
}

async function testMarkdownPreviewIsSafeAndKeepsLongDescription() {
    const container = document.createElement("div");
    document.body.append(container);
    renderMarkdown(container, "## Заголовок\n\nТекст **жирный**\n\n1. Первый\n2. Второй\n\n- Пункт\n\n"
        + "<img src=x onerror=alert(1)><script>alert(2)</script>\n\n" + "x".repeat(20000));

    demoAssert(container.querySelector("h2"), "Markdown заголовок не отображается");
    demoAssert(container.querySelector("strong"), "Жирный текст не отображается");
    demoAssert(container.querySelectorAll("ol li").length === 2, "Нумерованный список не отображается");
    demoAssert(container.querySelectorAll("ul li").length === 1, "Маркированный список не отображается");
    demoAssert(container.querySelector("script") === null, "HTML script исполнен или вставлен в DOM");
    demoAssert(container.querySelector("img") === null, "HTML img вставлен в DOM");
    demoAssert(container.querySelector("[onerror]") === null, "Event handler попал в DOM");
    demoAssert(container.textContent.includes("<img src=x onerror=alert(1)>"), "HTML не экранирован");
    demoAssert(container.textContent.length >= 20000, "Описание 20 000 символов обрезано");
    container.remove();
}

async function testBugDraftEditConfirmAndReload() {
    const initial = demoRequest("bug-1", "A", "BUG_REPORT", {description: null});
    await demoLogin([demoSummary("A", "Тема A")]);
    await demoOpen("A", "Тема A", demoPair("request-1", "Дефект"), initial);
    const card = demoRequestCard("bug-1");
    demoAssert(card, "FORMING баг-репорт не отображается");
    const description = card.querySelector('[data-field="description"]');
    description.value = "Ручное описание";
    description.dispatchEvent(new Event("input", {bubbles: true}));
    card.querySelector(".request-save").click();
    const save = demoPending("/api/support-bot/requests/bug-1", "PUT");
    const saveBody = JSON.parse(save.options.body);
    demoAssert(saveBody.revision === 1 && saveBody.description === "Ручное описание",
        "PUT не содержит исходную revision и правку");
    const saved = demoRequest("bug-1", "A", "BUG_REPORT", {revision: 2, description: "Ручное описание"});
    demoRespond(save, 200, saved);
    await demoRequestReload("A", "Тема A", saved);

    const current = demoRequestCard("bug-1");
    current.querySelector(".request-confirm").click();
    current.querySelector(".request-confirm").click();
    const confirm = demoPending("/api/support-bot/requests/bug-1/confirm", "POST");
    const body = JSON.parse(confirm.options.body);
    demoAssert(body.revision === 2 && Object.keys(body).length === 1,
        "Confirm содержит не только актуальную revision");
    demoAssert(demoCalls.filter(call => !call.settled && call.path.endsWith("/confirm")).length === 1,
        "Двойной клик создал второй confirm");
    const confirmed = demoRequest("bug-1", "A", "BUG_REPORT", {
        revision: 2, status: "PENDING", number: "BUG-000001"
    });
    confirmed.description = "Ручное описание";
    demoRespond(confirm, 200, confirmed);
    await demoRequestReload("A", "Тема A", confirmed);
    const finalCard = demoRequestCard("bug-1");
    demoAssert(finalCard.textContent.includes("BUG-000001"), "После reload потерян номер");
    demoAssert(finalCard.textContent.includes("электронной почте"), "Не показан канал ответа");
    demoAssert(finalCard.querySelector(".request-confirm") === null, "PENDING допускает повторное редактирование действием");
    demoAssert(finalCard.querySelector('[data-field="description"]').readOnly,
        "PENDING поле осталось редактируемым");
}

async function testEscalationConfirm() {
    const draft = demoRequest("esc-1", "A", "ESCALATION");
    await demoLogin([demoSummary("A", "Тема A")]);
    await demoOpen("A", "Тема A", demoPair("request-1", "Нужен специалист"), draft);
    demoRequestCard("esc-1").querySelector(".request-confirm").click();
    const confirm = demoPending("/api/support-bot/requests/esc-1/confirm", "POST");
    demoAssert(JSON.parse(confirm.options.body).revision === 1, "Неверная revision эскалации");
    const confirmed = demoRequest("esc-1", "A", "ESCALATION", {status: "PENDING", number: "ESC-000001"});
    demoRespond(confirm, 200, confirmed);
    await demoRequestReload("A", "Тема A", confirmed);
    demoAssert(demoRequestCard("esc-1").textContent.includes("ESC-000001"), "Эскалация не получила номер");
}

async function testIncompleteDraftDoesNotSendConfirm() {
    const draft = demoRequest("bug-1", "A", "BUG_REPORT", {description: null});
    await demoLogin([demoSummary("A", "Тема A")]);
    await demoOpen("A", "Тема A", demoPair("request-1", "Дефект"), draft);
    demoRequestCard("bug-1").querySelector(".request-confirm").click();
    await demoFlush();
    demoAssert(!demoCalls.some(call => call.method === "POST" && call.path.endsWith("/confirm")),
        "Незаполненный черновик отправил confirm");
    demoAssert(demoRequestCard("bug-1").textContent.includes("Заполните обязательные поля"),
        "Не показаны обязательные поля");
    demoAssert(demoRequestCard("bug-1").querySelector('[data-field="description"]')
        .classList.contains("request-field-missing"), "Незаполненное поле не подсвечено");
}

async function testUnsavedChangesDisableConfirm() {
    for (const type of ["BUG_REPORT", "ESCALATION"]) {
        const id = type === "BUG_REPORT" ? "bug-dirty" : "esc-dirty";
        const field = "title";
        const draft = demoRequest(id, "A", type);
        await demoLogin([demoSummary("A", "Тема A")]);
        await demoOpen("A", "Тема A", demoPair("request-1", "Черновик"), draft);
        const card = demoRequestCard(id);
        const input = card.querySelector(`[data-field="${field}"]`);
        input.value = "Несохранённая правка";
        input.dispatchEvent(new Event("input", {bubbles: true}));
        const confirm = card.querySelector(".request-confirm");
        demoAssert(confirm.disabled, `${type}: confirm доступен до сохранения правки`);
        demoAssert(card.textContent.includes("Сначала сохраните правки"),
            `${type}: не объяснено, почему confirm отключён`);
        confirm.click();
        await demoFlush();
        demoAssert(!demoCalls.some(call => call.method === "POST" && call.path.endsWith("/confirm")),
            `${type}: несохранённый текст подтверждён старой revision`);
        demoClick("logout-button");
        await demoFlush();
    }
}

async function testConfirmedCardAlwaysUsesServerValues() {
    const draft = demoRequest("bug-confirmed", "A");
    await demoLogin([demoSummary("A", "Тема A")]);
    await demoOpen("A", "Тема A", demoPair("request-1", "Дефект"), draft);
    const input = demoRequestCard("bug-confirmed").querySelector('[data-field="title"]');
    input.value = "Локальный текст, который не подтверждался";
    input.dispatchEvent(new Event("input", {bubbles: true}));
    demoRequestCard("bug-confirmed").querySelector(".request-refresh").click();
    const confirmed = demoRequest("bug-confirmed", "A", "BUG_REPORT", {
        status: "PENDING", number: "BUG-000042"
    });
    await demoRequestReload("A", "Тема A", confirmed);
    const card = demoRequestCard("bug-confirmed");
    demoAssert(card.querySelector('[data-field="title"]').value === "Сбой отчёта",
        "Локальная правка подменила подтверждённый серверный текст");
    demoAssert(card.querySelector('[data-field="title"]').readOnly,
        "Подтверждённая карточка стала редактируемой");
}

async function testConfirmationRetryUsesCurrentRevision() {
    const draft = demoRequest("bug-revision-key", "A");
    await demoLogin([demoSummary("A", "Тема A")]);
    await demoOpen("A", "Тема A", demoPair("request-1", "Дефект"), draft);
    demoRequestCard("bug-revision-key").querySelector(".request-confirm").click();
    const first = demoPending("/api/support-bot/requests/bug-revision-key/confirm", "POST");
    const firstBody = JSON.parse(first.options.body);
    demoReject(first);
    await demoFlush();
    demoRequestCard("bug-revision-key").querySelector(".request-refresh").click();
    const current = demoRequest("bug-revision-key", "A", "BUG_REPORT", {revision: 2});
    current.title = "Серверная редакция 2";
    await demoRequestReload("A", "Тема A", current);
    demoRequestCard("bug-revision-key").querySelector(".request-confirm").click();
    const retry = demoPending("/api/support-bot/requests/bug-revision-key/confirm", "POST");
    const body = JSON.parse(retry.options.body);
    demoAssert(firstBody.revision === 1 && Object.keys(firstBody).length === 1,
        "Первый confirm содержит лишние поля");
    demoAssert(body.revision === 2 && Object.keys(body).length === 1,
        "Confirm новой редакции содержит неверные поля");
}

async function testConfirmRetryKeepsRevision() {
    const draft = demoRequest("bug-1", "A");
    await demoLogin([demoSummary("A", "Тема A")]);
    await demoOpen("A", "Тема A", demoPair("request-1", "Дефект"), draft);
    demoRequestCard("bug-1").querySelector(".request-confirm").click();
    const first = demoPending("/api/support-bot/requests/bug-1/confirm", "POST");
    const firstBody = JSON.parse(first.options.body);
    demoReject(first);
    await demoFlush();
    demoAssert(demoRequestCard("bug-1").textContent.includes("Повторите"),
        "Сетевой confirm не предлагает повтор");
    demoAssert(!demoRequestCard("bug-1").textContent.includes("requestId"),
        "Текст ошибки предлагает устаревший confirmation requestId");
    demoRequestCard("bug-1").querySelector(".request-confirm").click();
    const retry = demoPending("/api/support-bot/requests/bug-1/confirm", "POST");
    const retryBody = JSON.parse(retry.options.body);
    demoAssert(retryBody.revision === firstBody.revision && Object.keys(retryBody).length === 1,
        "Retry confirm изменил тело запроса");
    demoRespond(retry, 503, {code: "PROVIDER_UNAVAILABLE"});
    await demoFlush();
    demoRequestCard("bug-1").querySelector(".request-confirm").click();
    const after503 = demoPending("/api/support-bot/requests/bug-1/confirm", "POST");
    const after503Body = JSON.parse(after503.options.body);
    demoAssert(after503Body.revision === firstBody.revision && Object.keys(after503Body).length === 1,
        "503 confirm изменил тело запроса");
}

async function testRevisionConflictKeepsEditorAndOffersRefresh() {
    const draft = demoRequest("bug-1", "A");
    await demoLogin([demoSummary("A", "Тема A")]);
    await demoOpen("A", "Тема A", demoPair("request-1", "Дефект"), draft);
    const editor = demoRequestCard("bug-1").querySelector('[data-field="title"]');
    editor.value = "Несохранённый заголовок";
    editor.dispatchEvent(new Event("input", {bubbles: true}));
    demoRequestCard("bug-1").querySelector(".request-save").click();
    demoRespond(demoPending("/api/support-bot/requests/bug-1", "PUT"), 409,
        {code: "DRAFT_REVISION_CONFLICT"});
    await demoFlush();
    demoAssert(demoRequestCard("bug-1").querySelector('[data-field="title"]').value
        === "Несохранённый заголовок", "Revision conflict потерял несохранённый текст");
    demoAssert(demoRequestCard("bug-1").textContent.includes("Обнов"),
        "Revision conflict не предлагает обновление");
    demoRequestCard("bug-1").querySelector(".request-refresh").click();
    const current = demoRequest("bug-1", "A", "BUG_REPORT", {revision: 2});
    await demoRequestReload("A", "Тема A", current);
    demoAssert(demoRequestCard("bug-1").textContent.includes("Редакция 2"),
        "Обновление не показало новую revision");
    const currentCard = demoRequestCard("bug-1");
    demoAssert(currentCard.querySelector('[data-field="title"]').value === "Сбой отчёта",
        "После обновления не показан серверный текст");
    const restore = currentCard.querySelector(".request-restore");
    demoAssert(restore, "После конфликта нельзя вернуть несохранённые правки");
    restore.click();
    demoAssert(demoRequestCard("bug-1").querySelector('[data-field="title"]').value
        === "Несохранённый заголовок", "Восстановление не вернуло текст пользователя");
    demoAssert(demoRequestCard("bug-1").querySelector(".request-confirm").disabled,
        "Восстановленная правка снова разрешила confirm без сохранения");
}

async function testClosedDialogRequestsAreReadOnly() {
    const confirmed = demoRequest("bug-1", "A", "BUG_REPORT", {status: "RESOLVED", number: "BUG-000009"});
    await demoLogin([demoSummary("A", "Закрытая тема", "CLOSED")]);
    await demoOpen("A", "Закрытая тема", demoPair("request-1", "Дефект"), confirmed);
    const card = demoRequestCard("bug-1");
    demoAssert(card.querySelector('[data-field="title"]').readOnly, "CLOSED разрешает редактирование");
    demoAssert(card.querySelector(".request-save") === null, "CLOSED показывает сохранение");
    demoAssert(card.querySelector(".request-confirm") === null, "CLOSED показывает подтверждение");
}

async function testFeedbackCreateUpdateAndReload() {
    const pair = [
        demoMessage("user-1", "request-1", "USER", "Вопрос"),
        demoMessage("bot-1", "request-1", "BOT", "Ответ", "user-1", {
            answerType: "AI", action: "ANSWER", knowledgeDocumentIds: [], sources: []
        })
    ];
    await demoLogin([demoSummary("A", "Тема A")]);
    await demoOpen("A", "Тема A", pair);
    const form = document.querySelector('[data-feedback-message="bot-1"]');
    demoAssert(form, "Итоговый BOT не получил форму оценки");
    form.querySelector(".feedback-rating").value = "5";
    form.querySelector(".feedback-comment").value = "Полезно";
    form.querySelector(".feedback-save").click();
    const save = demoPending("/api/support-bot/messages/bot-1/feedback", "PUT");
    const body = JSON.parse(save.options.body);
    demoAssert(body.rating === 5 && body.comment === "Полезно", "PUT оценки содержит неверные поля");
    demoRespond(save, 200, {messageId: "bot-1", rating: 5, comment: "Полезно",
        createdAt: "2026-12-18T10:00:00Z", updatedAt: "2026-12-18T10:00:00Z"});
    await demoFlush();
    pair[1].feedback = {rating: 5, comment: "Полезно"};
    demoClick("new-dialog-button");
    await demoOpen("A", "Тема A", pair);
    const current = document.querySelector('[data-feedback-message="bot-1"]');
    demoAssert(current.querySelector(".feedback-rating").value === "5", "Reload не восстановил оценку");
    current.querySelector(".feedback-rating").value = "1";
    current.querySelector(".feedback-comment").value = "Исправление";
    current.querySelector(".feedback-save").click();
    const update = demoPending("/api/support-bot/messages/bot-1/feedback", "PUT");
    demoAssert(JSON.parse(update.options.body).rating === 1, "Изменение оценки не использует PUT");
    demoRespond(update, 200, {messageId: "bot-1", rating: 1, comment: "Исправление",
        createdAt: "2026-12-18T10:00:00Z", updatedAt: "2026-12-18T10:01:00Z"});
    await demoFlush();
    demoAssert(document.querySelector('[data-feedback-message="bot-1"] .feedback-rating').value === "1",
        "Новая оценка не отображена");
}

async function testLateRequestSaveDoesNotLeakAcrossDialogs() {
    const draft = demoRequest("bug-1", "A");
    await demoLogin([demoSummary("A", "Тема A"), demoSummary("B", "Тема B")]);
    await demoOpen("A", "Тема A", demoPair("request-1", "Дефект"), draft);
    demoRequestCard("bug-1").querySelector(".request-save").click();
    const save = demoPending("/api/support-bot/requests/bug-1", "PUT");
    await demoOpen("B", "Тема B", demoPair("request-2", "Другой", "2"), null);
    demoRespond(save, 200, demoRequest("bug-1", "A", "BUG_REPORT", {revision: 2}));
    await demoFlush();
    demoAssert(demoRequestCard("bug-1") === null, "Поздний save A отрисовал карточку в B");
    demoAssert(!demoCalls.some(call => !call.settled && call.path === "/api/support-bot/dialogs/A"),
        "Поздний save A запустил GET после смены диалога");
}

async function testLateFeedbackAndLogoutCancelOperations() {
    const pair = [
        demoMessage("user-1", "request-1", "USER", "Вопрос"),
        demoMessage("bot-1", "request-1", "BOT", "Ответ", "user-1", {
            answerType: "AI", action: "ANSWER", knowledgeDocumentIds: [], sources: []
        })
    ];
    const draft = demoRequest("bug-1", "A");
    await demoLogin([demoSummary("A", "Тема A"), demoSummary("B", "Тема B")]);
    await demoOpen("A", "Тема A", pair, draft);
    document.querySelector('[data-feedback-message="bot-1"] .feedback-save').click();
    const feedback = demoPending("/api/support-bot/messages/bot-1/feedback", "PUT");
    demoRequestCard("bug-1").querySelector(".request-confirm").click();
    const confirm = demoPending("/api/support-bot/requests/bug-1/confirm", "POST");
    demoClick("logout-button");
    await demoFlush();
    demoAssert(feedback.settled && confirm.settled, "Выход не отменил feedback/confirm");
    demoAssert(document.getElementById("chat-view").hidden, "После выхода виден чат");
    demoAssert(!demoCalls.some(call => !call.settled && call.path === "/api/support-bot/dialogs/A"),
        "Выход запустил запоздалое обновление диалога");
}

async function testRequestEditorIsLockedWhilePending() {
    const draft = demoRequest("bug-1", "A");
    await demoLogin([demoSummary("A", "Тема A")]);
    await demoOpen("A", "Тема A", demoPair("request-1", "Дефект"), draft);
    demoRequestCard("bug-1").querySelector(".request-save").click();
    demoAssert(demoRequestCard("bug-1").querySelector('[data-field="title"]').readOnly,
        "Во время сохранения можно изменить неотправленное поле");
    demoRequestCard("bug-1").querySelector(".request-confirm").click();
    demoAssert(demoCalls.filter(call => !call.settled && call.path.endsWith("/confirm")).length === 0,
        "Во время save запущен confirm");
}

async function testFeedbackFailureKeepsEditedValues() {
    const pair = [
        demoMessage("user-1", "request-1", "USER", "Вопрос"),
        demoMessage("bot-1", "request-1", "BOT", "Ответ", "user-1", {
            answerType: "AI", action: "ANSWER", knowledgeDocumentIds: [], sources: []
        })
    ];
    await demoLogin([demoSummary("A", "Тема A")]);
    await demoOpen("A", "Тема A", pair);
    const form = document.querySelector('[data-feedback-message="bot-1"]');
    form.querySelector(".feedback-rating").value = "1";
    form.querySelector(".feedback-comment").value = "Несохранённый комментарий";
    form.querySelector(".feedback-save").click();
    demoRespond(demoPending("/api/support-bot/messages/bot-1/feedback", "PUT"), 503,
        {code: "PROVIDER_UNAVAILABLE"});
    await demoFlush();
    const current = document.querySelector('[data-feedback-message="bot-1"]');
    demoAssert(current.querySelector(".feedback-rating").value === "1",
        "Ошибка оценки откатила выбранный балл");
    demoAssert(current.querySelector(".feedback-comment").value === "Несохранённый комментарий",
        "Ошибка оценки потеряла комментарий");
}

async function testLongConversationScrollsInsideWorkspace() {
    const history = [];
    for (let index = 0; index < 20; index += 1) {
        history.push(...demoPair(`long-request-${index}`, `Вопрос ${index}\n${"Длинная строка истории.\n".repeat(8)}`, `long-${index}`));
    }
    await demoLogin([demoSummary("A", "Длинная история")]);
    demoRespond(demoPending("/api/support-bot/admin/knowledge/documents"), 200, {documents: []});
    await demoOpen("A", "Длинная история", history);
    const container = document.getElementById("messages");
    demoAssert(container.scrollHeight > container.clientHeight,
        `Длинная история не создала внутреннюю прокрутку: scrollHeight=${container.scrollHeight}, clientHeight=${container.clientHeight}`);
    container.scrollTop = container.scrollHeight;
    demoAssert(container.scrollTop > 0, "Контейнер сообщений не прокручивается");
}

function demoAdminRequest(id, dialogId, type, status = "PENDING") {
    return demoRequest(id, dialogId, type, {status, number: `TEST-${id}`});
}

function demoAdminDetails(request, contact) {
    return {
        request,
        messages: demoPair(`history-${request.id}`, "Сообщение из переписки", request.id),
        reporterContact: contact
    };
}

async function demoOpenAdminSection() {
    demoClick("admin-section-button");
    demoRespond(demoPending("/api/support-bot/admin/analytics/requests"), 200, {
        allTime: {total: 5, bugReports: 3, escalations: 2},
        last24Hours: {total: 2, bugReports: 1, escalations: 1},
        last30Days: {total: 4, bugReports: 2, escalations: 2}
    });
    await demoFlush();
}

async function demoOpenAdminRequest(request, contact) {
    document.querySelector(`[data-admin-request-id="${request.id}"]`).click();
    demoRespond(demoPending(`/api/support-bot/admin/requests/${request.id}`), 200,
        demoAdminDetails(request, contact));
    await demoFlush();
}

async function testSpecialistListFiltersAndHidesForming() {
    const bug = demoAdminRequest("bug-1", "A", "BUG_REPORT");
    const escalation = demoAdminRequest("esc-1", "B", "ESCALATION", "IN_PROGRESS");
    const forming = demoRequest("forming-1", "C", "BUG_REPORT");
    await demoLogin([]);
    demoClick("requests-section-button");
    demoRespond(demoPending("/api/support-bot/admin/requests"), 200,
        {requests: [bug, escalation, forming]});
    await demoFlush();
    demoAssert(document.querySelectorAll(".admin-request-item").length === 2,
        "Список специалиста показал FORMING");
    demoAssert(!document.getElementById("admin-requests-list").textContent.includes("forming-1"),
        "FORMING попал в список специалиста");

    demoInput("admin-request-type", "BUG_REPORT");
    demoRespond(demoPending("/api/support-bot/admin/requests?type=BUG_REPORT"), 200, {requests: [bug]});
    await demoFlush();
    demoAssert(document.querySelectorAll(".admin-request-item").length === 1,
        "Фильтр типа не ограничил список");

    demoInput("admin-request-status", "IN_PROGRESS");
    demoRespond(demoPending("/api/support-bot/admin/requests?type=BUG_REPORT&status=IN_PROGRESS"), 200,
        {requests: [demoAdminRequest("bug-progress", "D", "BUG_REPORT", "IN_PROGRESS")]});
    await demoFlush();
    demoAssert(document.querySelectorAll(".admin-request-item").length === 1,
        "Комбинированный фильтр не ограничил список");
}

async function testSpecialistCardShowsMarkdownHistoryAndContactStates() {
    const bug = demoAdminRequest("bug-1", "A", "BUG_REPORT");
    bug.description = "## Итог\n**Исправлено**<img src=x onerror=alert(1)>";
    const escalation = demoAdminRequest("esc-1", "B", "ESCALATION");
    const unavailable = demoAdminRequest("bug-2", "C", "BUG_REPORT");
    await demoLogin([]);
    demoClick("requests-section-button");
    demoRespond(demoPending("/api/support-bot/admin/requests"), 200,
        {requests: [bug, escalation, unavailable]});
    await demoFlush();

    await demoOpenAdminRequest(bug, {status: "AVAILABLE", email: "synthetic@example.test"});
    const details = document.getElementById("admin-request-details");
    demoAssert(details.querySelector(".request-markdown-preview h2").textContent === "Итог",
        "Markdown-заголовок не показан");
    demoAssert(details.querySelector(".request-markdown-preview strong").textContent === "Исправлено",
        "Жирный Markdown не показан");
    demoAssert(details.querySelectorAll("img").length === 0, "HTML из Markdown исполнен");
    demoAssert(details.querySelectorAll(".admin-history-message").length === 2, "Переписка не показана");
    demoAssert(details.textContent.includes("synthetic@example.test"), "Доступный email не показан");

    await demoOpenAdminRequest(escalation, {status: "NOT_PROVIDED", email: null});
    demoAssert(details.textContent.includes("Email не указан в профиле"), "Пустой email не отличим");
    await demoOpenAdminRequest(unavailable, {status: "UNAVAILABLE", email: null});
    demoAssert(details.textContent.includes("Не удалось получить email из профиля"),
        "Ошибка получения email не отличима");
}

async function testSpecialistStatusChangesWithoutEmail() {
    const bug = demoAdminRequest("bug-1", "A", "BUG_REPORT");
    await demoLogin([demoSummary("A", "Тема A")]);
    await demoOpen("A", "Тема A", demoPair("history-1", "Дефект"), bug);
    demoClick("requests-section-button");
    demoRespond(demoPending("/api/support-bot/admin/requests"), 200, {requests: [bug]});
    await demoFlush();
    await demoOpenAdminRequest(bug, {status: "UNAVAILABLE", email: null});

    demoInput("admin-status-select", "RESOLVED");
    demoClick("admin-status-save");
    const resolved = demoPending("/api/support-bot/admin/requests/bug-1/status", "PATCH");
    demoAssert(JSON.parse(resolved.options.body).status === "RESOLVED", "Первый статус неверен");
    demoRespond(resolved, 200, Object.assign({}, bug, {status: "RESOLVED"}));
    await demoFlush();
    demoAssert(document.querySelector(".admin-request-status-value").textContent === "RESOLVED",
        "RESOLVED не отображён специалисту");

    demoInput("admin-status-select", "IN_PROGRESS");
    demoClick("admin-status-save");
    const inProgress = demoPending("/api/support-bot/admin/requests/bug-1/status", "PATCH");
    demoAssert(JSON.parse(inProgress.options.body).status === "IN_PROGRESS", "Второй статус неверен");
    demoRespond(inProgress, 200, Object.assign({}, bug, {status: "IN_PROGRESS"}));
    await demoFlush();
    demoAssert(document.querySelector(".admin-request-status-value").textContent === "IN_PROGRESS",
        "IN_PROGRESS не отображён специалисту");
    demoAssert(!demoCalls.some(call => call.path.toLowerCase().includes("mail") || call.path.includes("sendSupportEmail")),
        "Смена статуса запустила отправку письма");

    demoClick("chat-section-button");
    demoAssert(demoRequestCard("bug-1").dataset.status === "IN_PROGRESS",
        "Пользователь не видит новый статус");
}

async function testLateAdminRequestDoesNotReplaceLatestSelection() {
    const first = demoAdminRequest("bug-a", "A", "BUG_REPORT");
    first.title = "Первая запись";
    const second = demoAdminRequest("bug-b", "B", "BUG_REPORT");
    second.title = "Вторая запись";
    await demoLogin([]);
    demoClick("requests-section-button");
    demoRespond(demoPending("/api/support-bot/admin/requests"), 200, {requests: [first, second]});
    await demoFlush();

    document.querySelector(`[data-admin-request-id="${first.id}"]`).click();
    document.querySelector(`[data-admin-request-id="${second.id}"]`).click();
    demoRespond(demoPending(`/api/support-bot/admin/requests/${second.id}`), 200,
        demoAdminDetails(second, {status: "AVAILABLE", email: "second@example.test"}));
    await demoFlush();
    demoRespond(demoPending(`/api/support-bot/admin/requests/${first.id}`), 200,
        demoAdminDetails(first, {status: "AVAILABLE", email: "first@example.test"}));
    await demoFlush();

    demoAssert(document.querySelector("#admin-request-details h2").textContent === "Вторая запись",
        "Поздний ответ первой записи заменил последний выбор специалиста");
    demoAssert(document.getElementById("admin-request-details").textContent.includes("second@example.test"),
        "Поздний ответ заменил контакт последнего выбора");
}

async function testAnalyticsShowsNineNumbers() {
    await demoLogin([]);
    await demoOpenAdminSection();
    const expectations = [
        ["allTime", "total", "5"], ["allTime", "bugReports", "3"], ["allTime", "escalations", "2"],
        ["last24Hours", "total", "2"], ["last24Hours", "bugReports", "1"], ["last24Hours", "escalations", "1"],
        ["last30Days", "total", "4"], ["last30Days", "bugReports", "2"], ["last30Days", "escalations", "2"]
    ];
    for (const [period, metric, value] of expectations) {
        const element = document.querySelector(`[data-period="${period}"] [data-metric="${metric}"]`);
        demoAssert(element && element.textContent === value, `Аналитика ${period}.${metric} != ${value}`);
    }
    demoAssert(document.getElementById("analytics-content").textContent.includes("За 24 часа"),
        "Нет подписи скользящих суток");
    demoAssert(document.getElementById("analytics-content").textContent.includes("За 30 дней"),
        "Нет подписи скользящего месяца");
}

async function runDemoTests() {
    const tests = [
        ["Поздний POST не меняет выбор", testLateCreateDoesNotChangeSelection],
        ["Поздняя ошибка close не видна в другой теме", testLateCloseErrorDoesNotLeak],
        ["Выход во время списка не запускает GET деталей", testLogoutDuringListDoesNotStartDetails],
        ["Пара POST сохраняется при сбое GET", testPostPairSurvivesDetailsFailure],
        ["Неизменный текст допускает только retry", testUnchangedFailureOffersOnlyRetry],
        ["Direct AI явно помечен как ответ без базы знаний", testDirectAnswerModeLabel],
        ["Confirmed 503 перечитывает историю и допускает явный новый запрос", testConfirmedProviderErrorReloadsAndOffersNewRequest],
        ["Confirmed 502 первой отправки открывает возвращённый диалог", testConfirmedProviderErrorOnCreationUsesReturnedDialog],
        ["Unknown и BUSY допускают retry без requestId", testUnknownAndBusyOutcomesAllowRetryWithoutRequestId],
        ["Источник открывает исходный chunk с Bearer и textContent", testSourcesAndAuthorizedChunkViewer],
        ["REFUSAL и DRAFT не содержат источников и подтверждения", testRefusalAndDraftsHaveNoSourceControls],
        ["Список базы знаний использует Bearer и безопасный textContent", testKnowledgeListUsesAuthorizedApi],
        ["Markdown загружается multipart и обновляет список", testKnowledgeUploadUsesMultipartAndRefreshes],
        ["Документ отзывается по documentId и исчезает из активных", testKnowledgeWithdrawUsesDocumentIdAndRefreshes],
        ["Пустая загрузка документа не выполняет HTTP", testKnowledgeUploadRequiresFile],
        ["Сбой загрузки сохраняет список и файл с названием повтора", testKnowledgeUploadFailureKeepsRetryContext],
        ["Выход отменяет загрузку и очищает базу знаний", testKnowledgeUploadIsCancelledOnLogout],
        ["OFFER после CONFIRMED закрывает сообщения, но не правку FORMING", testOfferConfirmationClosesMessagesButAllowsDraftEdit],
        ["Markdown preview безопасен и сохраняет 20 000 символов", testMarkdownPreviewIsSafeAndKeepsLongDescription],
        ["BUG partial редактируется, подтверждается и восстанавливается", testBugDraftEditConfirmAndReload],
        ["Эскалация подтверждается через общий endpoint", testEscalationConfirm],
        ["Незаполненный черновик не отправляет confirm", testIncompleteDraftDoesNotSendConfirm],
        ["Несохранённые правки обоих типов блокируют confirm", testUnsavedChangesDisableConfirm],
        ["Подтверждённая карточка использует только серверный текст", testConfirmedCardAlwaysUsesServerValues],
        ["Confirm содержит только revision текущей редакции", testConfirmationRetryUsesCurrentRevision],
        ["Сетевой confirm сохраняет revision при повторах", testConfirmRetryKeepsRevision],
        ["Revision conflict сохраняет редактор и обновляет историю", testRevisionConflictKeepsEditorAndOffersRefresh],
        ["CLOSED карточки доступны только для чтения", testClosedDialogRequestsAreReadOnly],
        ["Оценка создаётся, изменяется и восстанавливается", testFeedbackCreateUpdateAndReload],
        ["Поздний save не переносится в другой диалог", testLateRequestSaveDoesNotLeakAcrossDialogs],
        ["Выход отменяет feedback и confirm", testLateFeedbackAndLogoutCancelOperations],
        ["Редактор записи блокируется на время запроса", testRequestEditorIsLockedWhilePending],
        ["Ошибка оценки сохраняет введённые значения", testFeedbackFailureKeepsEditedValues],
        ["Список специалиста скрывает FORMING и фильтруется", testSpecialistListFiltersAndHidesForming],
        ["Карточка специалиста показывает Markdown, историю и контакты", testSpecialistCardShowsMarkdownHistoryAndContactStates],
        ["Статусы специалиста меняются без отправки письма", testSpecialistStatusChangesWithoutEmail],
        ["Поздняя карточка не заменяет последний выбор специалиста", testLateAdminRequestDoesNotReplaceLatestSelection],
        ["Аналитика отображает девять показателей", testAnalyticsShowsNineNumbers],
        ["Длинная история прокручивается внутри рабочей области", testLongConversationScrollsInsideWorkspace]
    ];
    const results = [];
    for (const [name, test] of tests) {
        demoCalls.length = 0;
        try {
            await test();
            results.push(`PASS ${name}`);
        } catch (error) {
            results.push(`FAIL ${name}: ${error.message}`);
            demoClick("logout-button");
            await demoFlush();
        }
    }
    const failed = results.filter(result => result.startsWith("FAIL"));
    document.getElementById("test-results").textContent = results.join("\n");
    document.body.dataset.result = failed.length === 0 ? "pass" : "fail";
}
