package ru.erdc.isup.supportbot.ai.exception;

import java.util.UUID;
import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;

/** Ошибка провайдера, выбрасываемая наружу только после успешного commit пары. */
public class ProviderResponseException extends RuntimeException {
    private final ProviderErrorCode errorCode;
    private final UUID dialogId;

    public ProviderResponseException(ProviderErrorCode errorCode, UUID dialogId) {
        super(errorCode.name());
        this.errorCode = errorCode;
        this.dialogId = dialogId;
    }

    public ProviderErrorCode errorCode() {
        return errorCode;
    }

    public UUID dialogId() {
        return dialogId;
    }
}
