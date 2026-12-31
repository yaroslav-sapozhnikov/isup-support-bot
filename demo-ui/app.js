(() => {
    "use strict";

    const elements = {
        loginView: document.getElementById("login-view"),
        chatView: document.getElementById("chat-view"),
        loginForm: document.getElementById("login-form"),
        tokenInput: document.getElementById("token-input"),
        loginButton: document.getElementById("login-button"),
        loginError: document.getElementById("login-error"),
        userId: document.getElementById("user-id"),
        logoutButton: document.getElementById("logout-button"),
        newDialogButton: document.getElementById("new-dialog-button"),
        dialogList: document.getElementById("dialog-list"),
        knowledgeList: document.getElementById("knowledge-list"),
        knowledgeError: document.getElementById("knowledge-error"),
        knowledgeRefreshButton: document.getElementById("knowledge-refresh-button"),
        knowledgeUploadForm: document.getElementById("knowledge-upload-form"),
        knowledgeFile: document.getElementById("knowledge-file"),
        knowledgeTitle: document.getElementById("knowledge-title"),
        knowledgeUploadButton: document.getElementById("knowledge-upload-button"),
        knowledgeStatus: document.getElementById("knowledge-status"),
        dialogTitle: document.getElementById("dialog-title"),
        dialogMeta: document.getElementById("dialog-meta"),
        closeDialogButton: document.getElementById("close-dialog-button"),
        messages: document.getElementById("messages"),
        closedNote: document.getElementById("closed-note"),
        messageForm: document.getElementById("message-form"),
        messageInput: document.getElementById("message-input"),
        sendButton: document.getElementById("send-button"),
        retryButton: document.getElementById("retry-button"),
        newRequestButton: document.getElementById("new-request-button"),
        refreshDialogButton: document.getElementById("refresh-dialog-button"),
        operationStatus: document.getElementById("operation-status"),
        operationError: document.getElementById("operation-error"),
        chatWorkspace: document.getElementById("chat-workspace"),
        requestsWorkspace: document.getElementById("requests-workspace"),
        adminWorkspace: document.getElementById("admin-workspace"),
        chatSectionButton: document.getElementById("chat-section-button"),
        requestsSectionButton: document.getElementById("requests-section-button"),
        adminSectionButton: document.getElementById("admin-section-button"),
        adminRequestsRefresh: document.getElementById("admin-requests-refresh"),
        adminRequestType: document.getElementById("admin-request-type"),
        adminRequestStatus: document.getElementById("admin-request-status"),
        adminRequestsError: document.getElementById("admin-requests-error"),
        adminRequestsList: document.getElementById("admin-requests-list"),
        adminRequestDetails: document.getElementById("admin-request-details"),
        analyticsRefresh: document.getElementById("analytics-refresh"),
        analyticsError: document.getElementById("analytics-error"),
        analyticsContent: document.getElementById("analytics-content")
    };

    let token = null;
    let userId = null;
    let sessionGeneration = 0;
    let selectionGeneration = 0;
    let listGeneration = 0;
    let knowledgeGeneration = 0;
    let dialogs = [];
    let knowledgeDocuments = [];
    let knowledgeError = "";
    let knowledgeStatus = "";
    let knowledgeUploading = false;
    let knowledgeTitleEdited = false;
    const knowledgeWithdrawOperations = new Set();
    let selectedDialogId = null;
    let currentDialog = null;
    let currentRequest = null;
    let creating = true;
    let messages = [];
    let viewError = "";
    let detailsController = null;
    const sessionControllers = new Set();
    const pendingOperations = new Map();
    const requestOperations = new Map();
    const requestEdits = new Map();
    const feedbackOperations = new Set();
    const feedbackErrors = new Map();
    const feedbackEdits = new Map();
    let activeSection = "chat";
    let adminRequests = [];
    let currentAdminRequest = null;
    let adminRequestsError = "";
    let adminRequestsGeneration = 0;
    let adminRequestDetailsGeneration = 0;
    let analytics = null;
    let analyticsError = "";
    let analyticsGeneration = 0;
    const adminStatusOperations = new Set();

    function normalizeToken(value) {
        return value.trim().replace(/^Bearer\s+/i, "");
    }

    function context() {
        return {generation: sessionGeneration, userId, token};
    }

    function isCurrent(captured) {
        return captured.generation === sessionGeneration && captured.userId === userId;
    }

    function resetSession() {
        sessionGeneration += 1;
        selectionGeneration += 1;
        listGeneration += 1;
        knowledgeGeneration += 1;
        for (const controller of sessionControllers) {
            controller.abort();
        }
        sessionControllers.clear();
        detailsController = null;
        token = null;
        userId = null;
        dialogs = [];
        knowledgeDocuments = [];
        knowledgeError = "";
        knowledgeStatus = "";
        knowledgeUploading = false;
        knowledgeTitleEdited = false;
        knowledgeWithdrawOperations.clear();
        selectedDialogId = null;
        currentDialog = null;
        currentRequest = null;
        creating = true;
        messages = [];
        viewError = "";
        pendingOperations.clear();
        requestOperations.clear();
        requestEdits.clear();
        feedbackOperations.clear();
        feedbackErrors.clear();
        feedbackEdits.clear();
        activeSection = "chat";
        adminRequests = [];
        currentAdminRequest = null;
        adminRequestsError = "";
        adminRequestsGeneration += 1;
        adminRequestDetailsGeneration += 1;
        analytics = null;
        analyticsError = "";
        analyticsGeneration += 1;
        adminStatusOperations.clear();
        elements.messageInput.value = "";
        elements.knowledgeFile.value = "";
        elements.knowledgeTitle.value = "";
        elements.adminRequestType.value = "";
        elements.adminRequestStatus.value = "";
        elements.tokenInput.value = "";
        elements.userId.textContent = "";
        elements.loginButton.disabled = false;
    }

    function logout(message = "") {
        resetSession();
        elements.loginError.textContent = message;
        render();
    }

    async function api(path, options = {}, captured = context()) {
        const controller = options.controller || new AbortController();
        sessionControllers.add(controller);
        try {
            const headers = {Authorization: `Bearer ${captured.token}`};
            const formData = options.body instanceof FormData;
            if (options.body !== undefined && !formData) {
                headers["Content-Type"] = "application/json";
            }
            const response = await fetch(path, {
                method: options.method || "GET",
                headers,
                body: options.body === undefined || formData ? options.body : JSON.stringify(options.body),
                signal: controller.signal
            });
            let data = null;
            const text = await response.text();
            if (text) {
                try {
                    data = JSON.parse(text);
                } catch {
                    data = null;
                }
            }
            if (!isCurrent(captured)) {
                return null;
            }
            if (response.status === 401) {
                logout("Вход истёк. Введите токен повторно.");
                return null;
            }
            return {response, data};
        } catch (error) {
            if (!isCurrent(captured) || error.name === "AbortError") {
                return null;
            }
            throw error;
        } finally {
            sessionControllers.delete(controller);
        }
    }

    async function login(event) {
        event.preventDefault();
        const candidate = normalizeToken(elements.tokenInput.value);
        if (!candidate) {
            elements.loginError.textContent = "Введите токен.";
            return;
        }
        resetSession();
        const captured = {generation: sessionGeneration, userId: null, token: candidate};
        const controller = new AbortController();
        sessionControllers.add(controller);
        elements.loginButton.disabled = true;
        elements.loginError.textContent = "";
        try {
            const response = await fetch("/api/support-bot/me", {
                headers: {Authorization: `Bearer ${candidate}`},
                signal: controller.signal
            });
            const data = await response.json().catch(() => null);
            if (captured.generation !== sessionGeneration) {
                return;
            }
            if (response.status === 200 && data && data.userId) {
                token = candidate;
                userId = data.userId;
                elements.tokenInput.value = "";
                render();
                await Promise.all([refreshList(), refreshKnowledge()]);
            } else if (response.status === 401) {
                elements.loginError.textContent = "Токен не принят. Проверьте тестовый Bearer-токен.";
            } else {
                elements.loginError.textContent = "Сервис недоступен или вернул неожиданный ответ.";
            }
        } catch (error) {
            if (captured.generation === sessionGeneration && error.name !== "AbortError") {
                elements.loginError.textContent = "Не удалось связаться с локальным gateway.";
            }
        } finally {
            sessionControllers.delete(controller);
            if (captured.generation === sessionGeneration) {
                elements.loginButton.disabled = false;
            }
        }
    }

    async function refreshList() {
        if (!token) {
            return;
        }
        const version = ++listGeneration;
        const captured = context();
        try {
            const result = await api("/api/support-bot/dialogs", {}, captured);
            if (!result || version !== listGeneration || !isCurrent(captured)) {
                return;
            }
            if (result.response.status === 200) {
                dialogs = result.data.dialogs;
                renderList();
            } else {
                viewError = "Не удалось загрузить список диалогов.";
                renderStatus();
            }
        } catch {
            if (version === listGeneration && isCurrent(captured)) {
                viewError = "Список диалогов временно недоступен.";
                renderStatus();
            }
        }
    }

    async function refreshKnowledge() {
        if (!token) {
            return;
        }
        const version = ++knowledgeGeneration;
        const captured = context();
        try {
            const result = await api("/api/support-bot/admin/knowledge/documents", {}, captured);
            if (!result || version !== knowledgeGeneration || !isCurrent(captured)) {
                return;
            }
            if (result.response.status === 200) {
                knowledgeDocuments = result.data.documents;
                knowledgeError = "";
            } else {
                knowledgeError = "Не удалось загрузить список документов.";
            }
            renderKnowledge();
        } catch {
            if (version === knowledgeGeneration && isCurrent(captured)) {
                knowledgeError = "Список документов временно недоступен.";
                renderKnowledge();
            }
        }
    }

    function selectKnowledgeFile() {
        knowledgeStatus = "";
        knowledgeError = "";
        const file = elements.knowledgeFile.files[0];
        if (!knowledgeTitleEdited) {
            elements.knowledgeTitle.value = file ? file.name.replace(/\.md$/i, "") : "";
        }
        renderKnowledge();
    }

    async function uploadKnowledge(event) {
        event.preventDefault();
        if (knowledgeUploading) {
            return;
        }
        const file = elements.knowledgeFile.files[0];
        const title = elements.knowledgeTitle.value.trim();
        if (!file || !title) {
            knowledgeError = "Выберите Markdown-файл и укажите название документа.";
            renderKnowledge();
            return;
        }
        const body = new FormData();
        body.append("title", title);
        body.append("file", file);
        knowledgeUploading = true;
        knowledgeError = "";
        knowledgeStatus = "Загрузка и подготовка документа…";
        renderKnowledge();
        const captured = context();
        let uploaded = false;
        try {
            const result = await api("/api/support-bot/admin/knowledge/documents",
                {method: "POST", body}, captured);
            if (!result || !isCurrent(captured)) {
                return;
            }
            if (result.response.status === 200) {
                knowledgeStatus = `Документ загружен · ${result.data.status}`;
                elements.knowledgeFile.value = "";
                elements.knowledgeTitle.value = "";
                knowledgeTitleEdited = false;
                uploaded = true;
            } else {
                knowledgeStatus = "";
                knowledgeError = result.response.status >= 500
                    ? "Документ не загружен. Повторите запрос с тем же файлом и названием."
                    : "Документ отклонён. Проверьте Markdown, название и размер файла.";
            }
        } catch {
            if (isCurrent(captured)) {
                knowledgeStatus = "";
                knowledgeError = "Сервис недоступен. Повторите загрузку с тем же файлом и названием.";
            }
        } finally {
            if (isCurrent(captured)) {
                knowledgeUploading = false;
                renderKnowledge();
            }
        }
        if (uploaded && isCurrent(captured)) {
            await refreshKnowledge();
        }
    }

    function renderKnowledge() {
        elements.knowledgeList.replaceChildren();
        elements.knowledgeError.textContent = knowledgeError;
        elements.knowledgeStatus.textContent = knowledgeStatus;
        elements.knowledgeUploadButton.disabled = knowledgeUploading;
        elements.knowledgeUploadButton.textContent = knowledgeUploading ? "Загрузка…" : "Загрузить документ";
        if (knowledgeDocuments.length === 0) {
            const empty = document.createElement("p");
            empty.className = "muted";
            empty.textContent = "Документов пока нет.";
            elements.knowledgeList.append(empty);
            return;
        }
        for (const documentItem of knowledgeDocuments) {
            const card = document.createElement("article");
            card.className = "knowledge-document";
            card.dataset.documentId = documentItem.documentId;
            const title = document.createElement("h3");
            title.className = "knowledge-document-title";
            title.textContent = documentItem.title;
            const details = document.createElement("p");
            details.className = "knowledge-document-meta";
            details.textContent = `${documentItem.status} · ${documentItem.chunkCount} фрагментов`;
            const id = document.createElement("p");
            id.className = "knowledge-document-meta";
            id.textContent = documentItem.documentId;
            card.append(title, details, id);
            if (documentItem.status !== "WITHDRAWN") {
                const withdraw = document.createElement("button");
                withdraw.type = "button";
                withdraw.className = "knowledge-withdraw danger";
                withdraw.textContent = knowledgeWithdrawOperations.has(documentItem.documentId)
                    ? "Отзыв…" : "Отозвать";
                withdraw.disabled = knowledgeWithdrawOperations.has(documentItem.documentId);
                withdraw.addEventListener("click", () => withdrawKnowledge(documentItem.documentId));
                card.append(withdraw);
            }
            elements.knowledgeList.append(card);
        }
    }

    async function withdrawKnowledge(documentId) {
        if (knowledgeWithdrawOperations.has(documentId)) {
            return;
        }
        knowledgeWithdrawOperations.add(documentId);
        knowledgeError = "";
        knowledgeStatus = "Отзыв документа…";
        renderKnowledge();
        const captured = context();
        let withdrawn = false;
        try {
            const result = await api(`/api/support-bot/admin/knowledge/documents/${documentId}/withdraw`,
                {method: "POST"}, captured);
            if (!result || !isCurrent(captured)) {
                return;
            }
            if (result.response.status === 200) {
                knowledgeStatus = `Документ отозван · ${result.data.status}`;
                withdrawn = true;
            } else {
                knowledgeStatus = "";
                knowledgeError = "Не удалось отозвать документ. Обновите список и повторите.";
            }
        } catch {
            if (isCurrent(captured)) {
                knowledgeStatus = "";
                knowledgeError = "Сервис недоступен. Повторите отзыв документа.";
            }
        } finally {
            if (isCurrent(captured)) {
                knowledgeWithdrawOperations.delete(documentId);
                renderKnowledge();
            }
        }
        if (withdrawn && isCurrent(captured)) {
            await refreshKnowledge();
        }
    }

    function chooseNewDialog() {
        selectionGeneration += 1;
        if (detailsController) {
            detailsController.abort();
        }
        selectedDialogId = null;
        currentDialog = null;
        currentRequest = null;
        creating = true;
        messages = [];
        viewError = "";
        elements.messageInput.value = "";
        render();
    }

    function chooseDialog(dialogId) {
        if (dialogId === selectedDialogId && !creating) {
            return;
        }
        selectedDialogId = dialogId;
        creating = false;
        currentDialog = dialogs.find(dialog => dialog.dialogId === dialogId) || null;
        currentRequest = null;
        messages = [];
        viewError = "";
        elements.messageInput.value = "";
        render();
        loadDialog(dialogId);
    }

    async function loadDialog(dialogId) {
        const selection = ++selectionGeneration;
        const captured = context();
        if (detailsController) {
            detailsController.abort();
        }
        detailsController = new AbortController();
        try {
            const result = await api(`/api/support-bot/dialogs/${dialogId}`,
                {controller: detailsController}, captured);
            if (!result || selection !== selectionGeneration || dialogId !== selectedDialogId || creating) {
                return;
            }
            if (result.response.status === 200) {
                currentDialog = result.data.dialog;
                messages = result.data.messages;
                currentRequest = result.data.request || null;
                viewError = "";
            } else {
                viewError = "Не удалось загрузить историю диалога.";
            }
            render();
        } catch {
            if (selection === selectionGeneration && isCurrent(captured)) {
                viewError = "История временно недоступна.";
                renderStatus();
            }
        }
    }

    function targetKey(dialogId) {
        return dialogId || "new";
    }

    function isTargetSelected(pending) {
        return pending.selection === selectionGeneration
            && ((pending.dialogId === null && creating)
                || (pending.dialogId !== null && pending.dialogId === selectedDialogId && !creating));
    }

    function mergeMessages(savedMessages) {
        const byId = new Map(messages.map(message => [message.id, message]));
        for (const message of savedMessages) {
            byId.set(message.id, message);
        }
        messages = Array.from(byId.values());
    }

    function isConfirmedProviderError(result, pending) {
        if (!result || !result.response || !result.data) {
            return false;
        }
        const expectedCode = result.response.status === 502 ? "PROVIDER_INVALID_RESPONSE"
            : result.response.status === 503 ? "PROVIDER_UNAVAILABLE" : null;
        return expectedCode !== null && result.data.code === expectedCode
            && typeof result.data.dialogId === "string" && result.data.dialogId.length > 0
            && (pending.dialogId === null || pending.dialogId === result.data.dialogId);
    }

    async function startSend(retry = false, explicitNew = false) {
        const currentDialogId = creating ? null : selectedDialogId;
        const key = targetKey(currentDialogId);
        const previous = pendingOperations.get(key);
        const retryCreation = Boolean(retry && previous && previous.requestId);
        const dialogId = retryCreation ? null : currentDialogId;
        if (previous && previous.status === "sending") {
            return;
        }
        const text = (retry || explicitNew) && previous ? previous.text : elements.messageInput.value.trim();
        if (!text) {
            viewError = "Введите сообщение.";
            renderStatus();
            return;
        }
        const pending = {
            dialogId,
            requestId: dialogId === null
                ? (retry && previous ? previous.requestId : crypto.randomUUID())
                : null,
            operationId: crypto.randomUUID(),
            text,
            status: "sending",
            retryable: true,
            confirmed: false,
            busy: false,
            error: "",
            selection: selectionGeneration,
            generation: sessionGeneration,
            userId
        };
        pendingOperations.set(key, pending);
        elements.messageInput.value = text;
        viewError = "";
        render();
        const captured = context();
        const path = dialogId === null
            ? "/api/support-bot/dialogs"
            : `/api/support-bot/dialogs/${dialogId}/messages`;
        let result;
        try {
            result = await api(path, {
                method: "POST",
                body: dialogId === null
                    ? {requestId: pending.requestId, text: pending.text}
                    : {text: pending.text}
            }, captured);
        } catch {
            result = {networkError: true};
        }
        if (!isCurrent(captured) || pendingOperations.get(key) !== pending) {
            return;
        }
        if (result && result.response && result.response.status === 200) {
            pendingOperations.delete(key);
            if (retryCreation) {
                pending.dialogId = result.data.dialog.dialogId;
            }
            const selected = isTargetSelected(pending);
            if (selected) {
                if (dialogId === null) {
                    selectedDialogId = result.data.dialog.dialogId;
                    creating = false;
                }
                currentDialog = result.data.dialog;
                mergeMessages(result.data.messages);
                elements.messageInput.value = "";
                render();
            }
            await refreshList();
            if (!isCurrent(captured) || !selected || pending.selection !== selectionGeneration) {
                return;
            }
            await loadDialog(selectedDialogId);
            return;
        }
        pending.status = "error";
        if (isConfirmedProviderError(result, pending)) {
            pending.confirmed = true;
            pending.error = pending.requestId
                ? "Ошибка провайдера сохранена. Повтор создания вернёт тот же исход; для нового сообщения используйте отдельную кнопку."
                : "Ошибка провайдера сохранена. Повтор создаст новую пару сообщений.";
            if (pending.dialogId === null) {
                pending.dialogId = result.data.dialogId;
                pendingOperations.delete(key);
                pendingOperations.set(targetKey(pending.dialogId), pending);
                if (pending.selection === selectionGeneration && creating) {
                    selectedDialogId = pending.dialogId;
                    creating = false;
                }
            }
            if (isTargetSelected(pending)) {
                render();
            }
            await refreshList();
            if (isCurrent(captured) && isTargetSelected(pending)) {
                await loadDialog(pending.dialogId);
                pending.selection = selectionGeneration;
                if (isTargetSelected(pending)) {
                    render();
                }
            }
            return;
        }
        const code = result && result.data ? result.data.code : null;
        if (result && result.response && result.response.status === 409 && code === "DIALOG_BUSY") {
            pending.busy = true;
            pending.error = "Запрос уже выполняется. Обновите историю или повторите позже.";
        } else if (!result || result.networkError || result.response.status >= 500) {
            pending.error = "Сервис недоступен или ответ не сохранён на экране. Повторите отправку.";
        } else {
            pending.retryable = false;
            if (code === "DIALOG_CLOSED") {
                pending.error = "Диалог уже завершён. История будет открыта только для чтения.";
                if (isTargetSelected(pending) && dialogId !== null) {
                    await loadDialog(dialogId);
                }
            } else if (code === "REQUEST_ID_CONFLICT") {
                pending.error = "Этот requestId уже использован для другого текста. Измените текст и отправьте заново.";
            } else {
                pending.error = "Запрос отклонён. Проверьте текст и сознательно начните новую отправку.";
            }
        }
        if (isTargetSelected(pending)) {
            render();
        }
    }

    async function refreshPendingHistory() {
        const pending = pendingOperations.get(targetKey(creating ? null : selectedDialogId));
        if (!pending || !pending.busy) {
            return;
        }
        if (pending.dialogId === null) {
            await refreshList();
            return;
        }
        const captured = context();
        await loadDialog(pending.dialogId);
        if (isCurrent(captured)) {
            pending.selection = selectionGeneration;
            if (isTargetSelected(pending)) {
                render();
            }
        }
    }

    async function closeSelectedDialog() {
        if (creating || !selectedDialogId) {
            return;
        }
        const dialogId = selectedDialogId;
        const pending = pendingOperations.get(targetKey(dialogId));
        if (pending && pending.status === "sending") {
            return;
        }
        const selection = selectionGeneration;
        const captured = context();
        const isSelected = () => isCurrent(captured)
            && selection === selectionGeneration
            && dialogId === selectedDialogId
            && !creating;
        elements.closeDialogButton.disabled = true;
        try {
            const result = await api(`/api/support-bot/dialogs/${dialogId}/close`, {method: "POST"}, captured);
            if (!result || !isSelected()) {
                return;
            }
            if (result.response.status === 200) {
                currentDialog = result.data;
                render();
                await refreshList();
                if (!isSelected()) {
                    return;
                }
                await loadDialog(dialogId);
            } else {
                viewError = "Не удалось завершить диалог.";
                renderStatus();
            }
        } catch {
            if (isSelected()) {
                viewError = "Сервис недоступен. Диалог не закрыт на экране; обновите историю.";
                renderStatus();
            }
        } finally {
            if (isSelected()) {
                render();
            }
        }
    }

    function render() {
        const authenticated = token !== null;
        elements.loginView.hidden = authenticated;
        elements.chatView.hidden = !authenticated;
        if (!authenticated) {
            elements.dialogList.replaceChildren();
            elements.knowledgeList.replaceChildren();
            elements.knowledgeError.textContent = "";
            elements.knowledgeStatus.textContent = "";
            elements.knowledgeUploadButton.disabled = false;
            elements.messages.replaceChildren();
            elements.adminRequestsList.replaceChildren();
            elements.adminRequestDetails.replaceChildren();
            elements.analyticsContent.replaceChildren();
            elements.adminRequestsError.textContent = "";
            elements.analyticsError.textContent = "";
            elements.operationStatus.textContent = "";
            elements.operationError.textContent = "";
            return;
        }
        elements.userId.textContent = `Пользователь: ${userId}`;
        elements.chatWorkspace.hidden = activeSection !== "chat";
        elements.requestsWorkspace.hidden = activeSection !== "requests";
        elements.adminWorkspace.hidden = activeSection !== "admin";
        elements.chatSectionButton.classList.toggle("selected", activeSection === "chat");
        elements.requestsSectionButton.classList.toggle("selected", activeSection === "requests");
        elements.adminSectionButton.classList.toggle("selected", activeSection === "admin");
        renderList();
        renderKnowledge();
        renderConversation();
        renderStatus();
        renderAdminRequests();
        renderAdminRequestDetails();
        renderAnalytics();
    }

    function renderList() {
        elements.dialogList.replaceChildren();
        if (dialogs.length === 0) {
            const empty = document.createElement("p");
            empty.className = "muted";
            empty.textContent = "Диалогов пока нет. Начните новый.";
            elements.dialogList.append(empty);
            return;
        }
        for (const dialog of dialogs) {
            const button = document.createElement("button");
            button.type = "button";
            button.className = "dialog-item";
            if (!creating && dialog.dialogId === selectedDialogId) {
                button.classList.add("selected");
            }
            const title = document.createElement("span");
            title.className = "dialog-item-title";
            title.textContent = dialog.title;
            const meta = document.createElement("span");
            meta.className = "dialog-item-meta";
            const status = dialog.status === "ACTIVE" ? "Активен" : "Завершён";
            meta.textContent = `${status} · ${formatTime(dialog.lastActivityAt)}`;
            button.append(title, meta);
            button.addEventListener("click", () => chooseDialog(dialog.dialogId));
            elements.dialogList.append(button);
        }
    }

    function botLabel(message) {
        if (message.answerType === "ERROR") {
            return "Ошибка провайдера";
        }
        if (message.answerType === "REFUSAL") {
            return "Отказ";
        }
        return message.answerType === "AI" ? "Ответ ИИ" : "Ответ бота";
    }

    function isDirectAnswer(message) {
        return message.answerType === "AI" && message.action === "ANSWER"
            && Array.isArray(message.knowledgeDocumentIds) && message.knowledgeDocumentIds.length === 0
            && Array.isArray(message.sources) && message.sources.length === 0;
    }

    function renderConversation() {
        const summary = currentDialog || dialogs.find(dialog => dialog.dialogId === selectedDialogId);
        elements.dialogTitle.textContent = creating ? "Новый диалог" : (summary ? summary.title : "Диалог");
        if (creating) {
            elements.dialogMeta.textContent = "Отправьте первый вопрос — диалог будет создан";
        } else if (summary) {
            const status = summary.status === "ACTIVE" ? "Активен" : "Завершён";
            elements.dialogMeta.textContent = `${status} · ${selectedDialogId}`;
        } else {
            elements.dialogMeta.textContent = selectedDialogId || "";
        }
        const closed = !creating && summary && summary.status === "CLOSED";
        elements.closedNote.hidden = !closed;
        elements.messageForm.hidden = closed;
        elements.closeDialogButton.hidden = creating || closed;
        renderSendControls();
        elements.messages.replaceChildren();
        if (messages.length === 0) {
            const empty = document.createElement("div");
            empty.className = "empty-state";
            empty.textContent = creating ? "Здесь появится первая пара вопроса и ответа бота." : "Загрузка истории…";
            elements.messages.append(empty);
        } else {
            for (const message of messages) {
                const article = document.createElement("article");
                article.className = `message ${message.author === "USER" ? "user" : "bot"}`;
                const label = document.createElement("div");
                label.className = "message-label";
                label.textContent = message.author === "USER" ? "Вы" : botLabel(message);
                const text = document.createElement("p");
                text.className = "message-text";
                text.textContent = message.text;
                const time = document.createElement("div");
                time.className = "message-time";
                time.textContent = formatTime(message.createdAt);
                article.append(label, text, time);
                if (message.author === "BOT" && isDirectAnswer(message)) {
                    const badge = document.createElement("span");
                    badge.className = "message-badge";
                    badge.textContent = "Без базы знаний";
                    article.append(badge);
                }
                if (message.author === "BOT") {
                    renderSources(article, message);
                    renderFeedback(article, message, closed);
                }
                elements.messages.append(article);
            }
        }
        renderRequests(closed);
    }

    function renderSources(article, message) {
        if (!Array.isArray(message.sources) || message.sources.length === 0) {
            return;
        }
        const container = document.createElement("div");
        container.className = "sources";
        const heading = document.createElement("div");
        heading.className = "sources-heading";
        heading.textContent = "Источники";
        container.append(heading);
        for (const source of message.sources) {
            const card = document.createElement("div");
            card.className = "source-card";
            const meta = document.createElement("div");
            meta.className = "source-meta";
            meta.textContent = `${source.sectionTitle} · ${source.documentTitle} · ${source.documentId}`;
            const quote = document.createElement("blockquote");
            quote.className = "source-quote";
            quote.textContent = source.quote;
            const open = document.createElement("button");
            open.type = "button";
            open.className = "source-open secondary";
            open.textContent = "Открыть раздел";
            open.addEventListener("click", () => openChunk(article, source));
            card.append(meta, quote, open);
            container.append(card);
        }
        article.append(container);
    }

    async function openChunk(article, source) {
        for (const existing of document.querySelectorAll(".chunk-viewer")) {
            existing.remove();
        }
        const viewer = document.createElement("div");
        viewer.id = "chunk-viewer";
        viewer.className = "chunk-viewer";
        viewer.textContent = "Загрузка раздела…";
        article.append(viewer);
        const selection = selectionGeneration;
        const captured = context();
        try {
            const result = await api(`/api/support-bot/knowledge/chunks/${encodeURIComponent(source.chunkId)}`,
                {}, captured);
            if (!result || !article.isConnected || selection !== selectionGeneration) {
                return;
            }
            viewer.replaceChildren();
            if (result.response.status === 200 && result.data) {
                const meta = document.createElement("div");
                meta.className = "source-meta";
                meta.textContent = `${result.data.sectionTitle} · ${result.data.documentTitle} · `
                    + `${result.data.documentId} · ${result.data.status}`;
                const content = document.createElement("p");
                content.className = "chunk-content";
                content.textContent = result.data.content;
                viewer.append(meta, content);
            } else {
                viewer.textContent = "Не удалось открыть раздел исходного документа.";
            }
        } catch {
            if (article.isConnected && selection === selectionGeneration && isCurrent(captured)) {
                viewer.textContent = "Раздел временно недоступен.";
            }
        }
    }

    function renderSendControls() {
        const pending = pendingOperations.get(targetKey(creating ? null : selectedDialogId));
        const sending = Boolean(pending && pending.status === "sending");
        const unchangedFailedText = Boolean(pending && pending.status === "error" && pending.retryable
            && elements.messageInput.value.trim() === pending.text);
        elements.closeDialogButton.disabled = sending;
        elements.messageInput.disabled = sending;
        elements.sendButton.disabled = sending || unchangedFailedText;
        elements.sendButton.textContent = sending ? "Отправка…" : "Отправить";
        elements.retryButton.hidden = !(pending && pending.status === "error" && pending.retryable)
            || !unchangedFailedText;
        elements.newRequestButton.hidden = !(pending && pending.confirmed) || !unchangedFailedText;
        elements.refreshDialogButton.hidden = !(pending && pending.busy) || !unchangedFailedText;
    }

    function renderStatus() {
        const pending = pendingOperations.get(targetKey(creating ? null : selectedDialogId));
        elements.operationStatus.textContent = pending && pending.status === "sending"
            ? "Запрос выполняется. Повторный submit заблокирован."
            : "";
        elements.operationError.textContent = pending && pending.status === "error" ? pending.error : viewError;
    }

    function requestFields() {
        return [["title", "Заголовок"], ["description", "Описание (Markdown)"]];
    }

    function serverRequestValues(request) {
        return {
            title: request.title === null || request.title === undefined ? "" : String(request.title),
            description: request.description === null || request.description === undefined
                ? "" : String(request.description)
        };
    }

    function requestValues(request) {
        const edited = requestEdits.get(request.id);
        if (request.status === "FORMING" && edited && edited.revision === request.revision) {
            return edited.values;
        }
        return serverRequestValues(request);
    }

    function hasUnsavedChanges(request, values) {
        const saved = serverRequestValues(request);
        return requestFields(request).some(([field]) => values[field] !== saved[field]);
    }

    function updateRequestControls(card, request) {
        const operation = requestOperations.get(request.id);
        const values = readRequestValues(card);
        const dirty = hasUnsavedChanges(request, values);
        const confirm = card.querySelector(".request-confirm");
        if (confirm) {
            confirm.disabled = dirty || Boolean(operation && operation.action);
        }
        const hint = card.querySelector(".request-save-hint");
        if (hint) {
            hint.textContent = dirty ? "Сначала сохраните правки." : "";
        }
        const missing = new Set(operation && operation.highlightMissing
            ? missingRequiredFields(request, values) : []);
        for (const input of card.querySelectorAll("[data-field]")) {
            input.classList.toggle("request-field-missing", missing.has(input.dataset.field));
        }
        const preview = card.querySelector(".request-markdown-preview");
        if (preview) {
            renderMarkdown(preview, values.description);
        }
    }

    function renderRequests(closed) {
        if (currentRequest) {
            const request = currentRequest;
            const card = document.createElement("article");
            card.className = "request-card";
            card.dataset.requestId = request.id;
            card.dataset.requestType = request.type;
            card.dataset.status = request.status;
            const heading = document.createElement("h3");
            heading.textContent = request.type === "BUG_REPORT" ? "Баг-репорт" : "Обращение специалисту";
            const meta = document.createElement("p");
            meta.className = "request-meta";
            meta.textContent = `${request.status} · Редакция ${request.revision}`
                + (request.number ? ` · ${request.number}` : "");
            card.append(heading, meta);
            const operation = requestOperations.get(request.id);
            const values = requestValues(request);
            const readOnly = request.status !== "FORMING";
            for (const [field, labelText] of requestFields(request)) {
                const label = document.createElement("label");
                label.textContent = labelText;
                const input = field === "title" ? document.createElement("input") : document.createElement("textarea");
                if (field === "title") {
                    input.type = "text";
                } else {
                    input.rows = 10;
                }
                input.dataset.field = field;
                input.value = values[field] === null || values[field] === undefined ? "" : String(values[field]);
                input.readOnly = readOnly || Boolean(operation && operation.action);
                input.placeholder = field === "description" ? "Заголовки ##, **жирный текст**, списки" : "";
                input.addEventListener("input", () => {
                    requestEdits.set(request.id, {revision: request.revision, values: readRequestValues(card)});
                    updateRequestControls(card, request);
                });
                label.append(input);
                card.append(label);
            }
            const preview = document.createElement("div");
            preview.className = "request-markdown-preview";
            card.append(preview);
            const error = document.createElement("p");
            error.className = "request-error error";
            error.textContent = operation ? operation.error : "";
            card.append(error);
            if (request.status === "FORMING") {
                const hint = document.createElement("p");
                hint.className = "request-save-hint";
                const save = document.createElement("button");
                save.type = "button";
                save.className = "request-save secondary";
                save.textContent = operation && operation.action === "save" ? "Сохранение…" : "Сохранить правки";
                save.disabled = Boolean(operation && operation.action);
                save.addEventListener("click", () => runRequestOperation(request, "save"));
                const confirm = document.createElement("button");
                confirm.type = "button";
                confirm.className = "request-confirm";
                confirm.textContent = operation && operation.action === "confirm"
                    ? "Отправка…" : "Отправить на рассмотрение";
                confirm.disabled = Boolean(operation && operation.action);
                confirm.addEventListener("click", () => runRequestOperation(request, "confirm"));
                const refresh = document.createElement("button");
                refresh.type = "button";
                refresh.className = "request-refresh secondary";
                refresh.textContent = "Обновить историю";
                refresh.addEventListener("click", () => loadDialog(request.dialogId));
                card.append(hint, save, confirm, refresh);
                const edited = requestEdits.get(request.id);
                if (edited && edited.revision !== request.revision) {
                    const restore = document.createElement("button");
                    restore.type = "button";
                    restore.className = "request-restore secondary";
                    restore.textContent = "Вернуть несохранённые правки";
                    restore.addEventListener("click", () => {
                        requestEdits.set(request.id, {revision: request.revision, values: edited.values});
                        render();
                    });
                    card.append(restore);
                }
            } else {
                const note = document.createElement("p");
                note.className = "request-confirmed-note";
                note.textContent = request.number
                    ? `Номер ${request.number}. Специалист ответит по электронной почте.` : "Запись доступна только для чтения.";
                card.append(note);
            }
            updateRequestControls(card, request);
            elements.messages.append(card);
        }
    }

    function readRequestValues(card) {
        const values = {};
        for (const input of card.querySelectorAll("[data-field]")) {
            values[input.dataset.field] = input.value;
        }
        return values;
    }

    function requestBody(request, action) {
        const values = readRequestValues(requestElement(request));
        if (action === "save") {
            return Object.assign({revision: request.revision}, values);
        }
        return {revision: request.revision};
    }

    function requestElement(request) {
        return elements.messages.querySelector(`[data-request-id="${request.id}"]`);
    }

    function missingRequiredFields(request, values) {
        return ["title", "description"].filter(field => !values[field] || !String(values[field]).trim());
    }

    async function runRequestOperation(request, action) {
        const existing = requestOperations.get(request.id);
        if (existing && existing.action) {
            return;
        }
        const card = requestElement(request);
        if (!card) {
            return;
        }
        const values = readRequestValues(card);
        requestEdits.set(request.id, {revision: request.revision, values});
        if (action === "confirm" && hasUnsavedChanges(request, values)) {
            requestOperations.set(request.id, {action: null, error: "Сначала сохраните правки."});
            updateRequestControls(card, request);
            return;
        }
        if (action === "confirm" && missingRequiredFields(request, values).length > 0) {
            requestOperations.set(request.id, {action: null, highlightMissing: true,
                error: "Заполните обязательные поля перед подтверждением."});
            render();
            return;
        }
        const pending = {action, error: ""};
        requestOperations.set(request.id, pending);
        render();
        const captured = context();
        const selection = selectionGeneration;
        const dialogId = request.dialogId;
        const path = `/api/support-bot/requests/${request.id}` + (action === "confirm" ? "/confirm" : "");
        const body = requestBody(request, action);
        let result;
        try {
            result = await api(path, {method: action === "save" ? "PUT" : "POST", body}, captured);
        } catch {
            result = null;
        }
        if (requestOperations.get(request.id) !== pending) {
            return;
        }
        requestOperations.delete(request.id);
        const current = isCurrent(captured) && selection === selectionGeneration
            && dialogId === selectedDialogId && !creating;
        if (!current) {
            return;
        }
        if (result && result.response.status === 200 && result.data) {
            currentRequest = result.data;
            requestEdits.delete(request.id);
            render();
            if (isCurrent(captured) && selection === selectionGeneration && dialogId === selectedDialogId) {
                await loadDialog(dialogId);
            }
            return;
        }
        const code = result && result.data ? result.data.code : null;
        let error = "Операция отклонена. Проверьте состояние записи.";
        let highlightMissing = false;
        if (code === "DRAFT_REVISION_CONFLICT" || code === "DIALOG_BUSY") {
            error = "Запись изменилась или обрабатывается. Обновите историю; несохранённый текст сохранён в форме.";
        } else if (code === "DRAFT_INCOMPLETE") {
            error = "Заполните обязательные поля перед подтверждением.";
            highlightMissing = true;
        } else if (!result || result.response.status >= 500) {
            error = "Сервис недоступен. Повторите запрос с той же редакцией.";
        }
        requestOperations.set(request.id, {action: null, error, highlightMissing});
        render();
    }

    function renderFeedback(article, message, closed) {
        const eligible = message.answerType === "AI" && message.action === "ANSWER"
            || message.answerType === "REFUSAL" && message.action === "REFUSE";
        if (!eligible) {
            return;
        }
        const container = document.createElement("div");
        container.className = "feedback";
        container.dataset.feedbackMessage = message.id;
        const label = document.createElement("label");
        label.textContent = "Оценка ответа";
        const rating = document.createElement("select");
        rating.className = "feedback-rating";
        for (let value = 1; value <= 5; value++) {
            const option = document.createElement("option");
            option.value = String(value);
            option.textContent = String(value);
            rating.append(option);
        }
        const edited = feedbackEdits.get(message.id);
        rating.value = edited ? edited.rating : (message.feedback ? String(message.feedback.rating) : "5");
        const comment = document.createElement("textarea");
        comment.rows = 2;
        comment.className = "feedback-comment";
        comment.placeholder = "Комментарий (необязательно)";
        comment.value = edited ? edited.comment
            : (message.feedback && message.feedback.comment ? message.feedback.comment : "");
        const save = document.createElement("button");
        save.type = "button";
        save.className = "feedback-save secondary";
        save.textContent = feedbackOperations.has(message.id) ? "Сохранение…" : "Сохранить оценку";
        save.disabled = closed || feedbackOperations.has(message.id);
        rating.disabled = closed || feedbackOperations.has(message.id);
        comment.readOnly = closed || feedbackOperations.has(message.id);
        const error = document.createElement("p");
        error.className = "feedback-error error";
        error.textContent = feedbackErrors.get(message.id) || "";
        const remember = () => feedbackEdits.set(message.id, {
            rating: rating.value,
            comment: comment.value
        });
        rating.addEventListener("change", remember);
        comment.addEventListener("input", remember);
        save.addEventListener("click", () => saveFeedback(message));
        label.append(rating);
        container.append(label, comment, save, error);
        article.append(container);
    }

    async function saveFeedback(message) {
        if (feedbackOperations.has(message.id)) {
            return;
        }
        const container = elements.messages.querySelector(`[data-feedback-message="${message.id}"]`);
        if (!container) {
            return;
        }
        const body = {
            rating: Number(container.querySelector(".feedback-rating").value),
            comment: container.querySelector(".feedback-comment").value
        };
        feedbackEdits.set(message.id, {rating: String(body.rating), comment: body.comment});
        feedbackOperations.add(message.id);
        feedbackErrors.delete(message.id);
        render();
        const captured = context();
        const selection = selectionGeneration;
        let result;
        try {
            result = await api(`/api/support-bot/messages/${message.id}/feedback`,
                {method: "PUT", body}, captured);
        } catch {
            result = null;
        }
        feedbackOperations.delete(message.id);
        const current = isCurrent(captured) && selection === selectionGeneration
            && messages.some(item => item.id === message.id);
        if (!current) {
            return;
        }
        if (result && result.response.status === 200 && result.data) {
            message.feedback = result.data;
            feedbackErrors.delete(message.id);
            feedbackEdits.delete(message.id);
        } else {
            feedbackErrors.set(message.id, "Оценка не сохранена. Повторите запрос.");
        }
        render();
    }

    async function showSection(section) {
        adminRequestDetailsGeneration += 1;
        activeSection = section;
        render();
        if (section === "requests") {
            await refreshAdminRequests();
        } else if (section === "admin") {
            await refreshAnalytics();
        }
    }

    async function refreshAdminRequests() {
        if (!token) {
            return;
        }
        const version = ++adminRequestsGeneration;
        const captured = context();
        const parameters = new URLSearchParams();
        if (elements.adminRequestType.value) {
            parameters.set("type", elements.adminRequestType.value);
        }
        if (elements.adminRequestStatus.value) {
            parameters.set("status", elements.adminRequestStatus.value);
        }
        const suffix = parameters.size > 0 ? `?${parameters}` : "";
        try {
            const result = await api(`/api/support-bot/admin/requests${suffix}`, {}, captured);
            if (!result || version !== adminRequestsGeneration || !isCurrent(captured)) {
                return;
            }
            if (result.response.status === 200) {
                adminRequests = result.data.requests || [];
                adminRequestsError = "";
            } else {
                adminRequestsError = "Не удалось загрузить обращения.";
            }
            renderAdminRequests();
        } catch {
            if (version === adminRequestsGeneration && isCurrent(captured)) {
                adminRequestsError = "Список обращений временно недоступен.";
                renderAdminRequests();
            }
        }
    }

    function renderAdminRequests() {
        elements.adminRequestsError.textContent = adminRequestsError;
        elements.adminRequestsList.replaceChildren();
        const confirmed = adminRequests.filter(request => request.status !== "FORMING");
        if (confirmed.length === 0) {
            const empty = document.createElement("p");
            empty.className = "muted";
            empty.textContent = "Подтверждённых обращений нет.";
            elements.adminRequestsList.append(empty);
            return;
        }
        for (const request of confirmed) {
            const button = document.createElement("button");
            button.type = "button";
            button.className = "dialog-item admin-request-item";
            button.dataset.adminRequestId = request.id;
            if (currentAdminRequest && currentAdminRequest.request.id === request.id) {
                button.classList.add("selected");
            }
            const title = document.createElement("span");
            title.className = "dialog-item-title";
            title.textContent = request.title || request.number || "Обращение";
            const meta = document.createElement("span");
            meta.className = "dialog-item-meta";
            meta.textContent = `${request.type} · ${request.status} · ${request.number || "без номера"}`;
            button.append(title, meta);
            button.addEventListener("click", () => loadAdminRequest(request.id));
            elements.adminRequestsList.append(button);
        }
    }

    async function loadAdminRequest(requestId) {
        const version = ++adminRequestDetailsGeneration;
        const captured = context();
        try {
            const result = await api(`/api/support-bot/admin/requests/${requestId}`, {}, captured);
            if (!result || version !== adminRequestDetailsGeneration || !isCurrent(captured)) {
                return;
            }
            if (result.response.status === 200) {
                currentAdminRequest = result.data;
                adminRequestsError = "";
            } else {
                adminRequestsError = "Не удалось открыть обращение.";
            }
            render();
        } catch {
            if (version === adminRequestDetailsGeneration && isCurrent(captured)) {
                adminRequestsError = "Карточка обращения временно недоступна.";
                renderAdminRequests();
            }
        }
    }

    function renderAdminRequestDetails() {
        elements.adminRequestDetails.replaceChildren();
        if (!currentAdminRequest) {
            const empty = document.createElement("p");
            empty.className = "empty-state";
            empty.textContent = "Выберите обращение";
            elements.adminRequestDetails.append(empty);
            return;
        }
        const request = currentAdminRequest.request;
        const heading = document.createElement("h2");
        heading.textContent = request.title || request.number || "Обращение";
        const meta = document.createElement("p");
        meta.className = "request-meta";
        const status = document.createElement("span");
        status.className = "admin-request-status-value";
        status.textContent = request.status;
        meta.append(document.createTextNode(`${request.type} · ${request.number || "без номера"} · `), status);
        const statusSelect = document.createElement("select");
        statusSelect.id = "admin-status-select";
        statusSelect.setAttribute("aria-label", "Рабочий статус");
        for (const value of ["PENDING", "IN_PROGRESS", "RESOLVED"]) {
            const option = document.createElement("option");
            option.value = value;
            option.textContent = value;
            statusSelect.append(option);
        }
        if (request.status === "CANCELLED") {
            const option = document.createElement("option");
            option.value = "CANCELLED";
            option.textContent = "CANCELLED";
            statusSelect.append(option);
        }
        statusSelect.value = request.status;
        statusSelect.disabled = adminStatusOperations.has(request.id);
        const save = document.createElement("button");
        save.id = "admin-status-save";
        save.type = "button";
        save.className = "secondary";
        save.textContent = adminStatusOperations.has(request.id) ? "Сохранение…" : "Изменить статус";
        save.disabled = adminStatusOperations.has(request.id);
        save.addEventListener("click", () => changeAdminStatus(request.id, statusSelect.value));
        const contact = document.createElement("p");
        contact.className = "admin-request-contact muted";
        const reporterContact = currentAdminRequest.reporterContact || {status: "UNAVAILABLE"};
        contact.textContent = reporterContact.status === "AVAILABLE"
            ? `Email: ${reporterContact.email}`
            : reporterContact.status === "NOT_PROVIDED"
                ? "Email не указан в профиле" : "Не удалось получить email из профиля";
        const preview = document.createElement("div");
        preview.className = "request-markdown-preview";
        renderMarkdown(preview, request.description);
        const historyHeading = document.createElement("h3");
        historyHeading.textContent = "Переписка";
        const history = document.createElement("div");
        history.className = "admin-request-history";
        for (const message of currentAdminRequest.messages || []) {
            const article = document.createElement("article");
            article.className = `admin-history-message ${message.author === "USER" ? "user" : "bot"}`;
            const author = document.createElement("strong");
            author.textContent = message.author === "USER" ? "Пользователь" : "Бот";
            const text = document.createElement("p");
            text.textContent = message.text;
            article.append(author, text);
            history.append(article);
        }
        elements.adminRequestDetails.append(heading, meta, statusSelect, save, contact, preview, historyHeading, history);
    }

    async function changeAdminStatus(requestId, status) {
        if (adminStatusOperations.has(requestId)) {
            return;
        }
        adminStatusOperations.add(requestId);
        adminRequestsError = "";
        render();
        const captured = context();
        try {
            const result = await api(`/api/support-bot/admin/requests/${requestId}/status`,
                {method: "PATCH", body: {status}}, captured);
            if (!result || !isCurrent(captured)) {
                return;
            }
            if (result.response.status === 200 && result.data) {
                adminRequests = adminRequests.map(request => request.id === requestId ? result.data : request);
                if (currentAdminRequest && currentAdminRequest.request.id === requestId) {
                    currentAdminRequest.request = result.data;
                }
                if (currentRequest && currentRequest.id === requestId) {
                    currentRequest = result.data;
                }
            } else {
                adminRequestsError = "Не удалось изменить статус.";
            }
        } catch {
            if (isCurrent(captured)) {
                adminRequestsError = "Сервис недоступен. Повторите изменение статуса.";
            }
        } finally {
            if (isCurrent(captured)) {
                adminStatusOperations.delete(requestId);
                render();
            }
        }
    }

    async function refreshAnalytics() {
        if (!token) {
            return;
        }
        const version = ++analyticsGeneration;
        const captured = context();
        try {
            const result = await api("/api/support-bot/admin/analytics/requests", {}, captured);
            if (!result || version !== analyticsGeneration || !isCurrent(captured)) {
                return;
            }
            if (result.response.status === 200) {
                analytics = result.data;
                analyticsError = "";
            } else {
                analyticsError = "Не удалось загрузить аналитику.";
            }
            renderAnalytics();
        } catch {
            if (version === analyticsGeneration && isCurrent(captured)) {
                analyticsError = "Аналитика временно недоступна.";
                renderAnalytics();
            }
        }
    }

    function renderAnalytics() {
        elements.analyticsError.textContent = analyticsError;
        elements.analyticsContent.replaceChildren();
        if (!analytics) {
            return;
        }
        for (const [period, label] of [["allTime", "За всё время"],
            ["last24Hours", "За 24 часа"], ["last30Days", "За 30 дней"]]) {
            const card = document.createElement("section");
            card.className = "analytics-period";
            card.dataset.period = period;
            const heading = document.createElement("h3");
            heading.textContent = label;
            card.append(heading);
            for (const [metric, metricLabel] of [["total", "Всего"],
                ["bugReports", "Баги"], ["escalations", "Эскалации"]]) {
                const row = document.createElement("p");
                row.className = "analytics-metric";
                const name = document.createElement("span");
                name.textContent = metricLabel;
                const value = document.createElement("strong");
                value.dataset.metric = metric;
                value.textContent = String(analytics[period][metric]);
                row.append(name, value);
                card.append(row);
            }
            elements.analyticsContent.append(card);
        }
    }

    function formatTime(value) {
        const date = new Date(value);
        return Number.isNaN(date.getTime()) ? "" : date.toLocaleString("ru-RU");
    }

    elements.loginForm.addEventListener("submit", login);
    elements.logoutButton.addEventListener("click", () => logout());
    elements.chatSectionButton.addEventListener("click", () => showSection("chat"));
    elements.requestsSectionButton.addEventListener("click", () => showSection("requests"));
    elements.adminSectionButton.addEventListener("click", () => showSection("admin"));
    elements.adminRequestsRefresh.addEventListener("click", refreshAdminRequests);
    elements.adminRequestType.addEventListener("input", refreshAdminRequests);
    elements.adminRequestStatus.addEventListener("input", refreshAdminRequests);
    elements.analyticsRefresh.addEventListener("click", refreshAnalytics);
    elements.newDialogButton.addEventListener("click", chooseNewDialog);
    elements.knowledgeRefreshButton.addEventListener("click", refreshKnowledge);
    elements.knowledgeUploadForm.addEventListener("submit", uploadKnowledge);
    elements.knowledgeFile.addEventListener("change", selectKnowledgeFile);
    elements.knowledgeTitle.addEventListener("input", () => {
        knowledgeTitleEdited = true;
    });
    elements.messageForm.addEventListener("submit", event => {
        event.preventDefault();
        startSend(false);
    });
    elements.retryButton.addEventListener("click", () => startSend(true));
    elements.newRequestButton.addEventListener("click", () => startSend(false, true));
    elements.refreshDialogButton.addEventListener("click", refreshPendingHistory);
    elements.messageInput.addEventListener("input", renderSendControls);
    elements.closeDialogButton.addEventListener("click", closeSelectedDialog);
    render();
})();
