package ru.erdc.isup.supportbot.request.model.record;

import ru.erdc.isup.supportbot.common.enumeration.RequestType;
import ru.erdc.isup.supportbot.request.enumeration.RequestStatus;

/**
 * Необязательные критерии списка подтверждённых обращений.
 * @param type Тип обращения.
 * @param status Рабочий статус обращения.
 */
public record RequestCriteria(RequestType type, RequestStatus status) {
}
