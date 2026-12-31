package ru.erdc.isup.supportbot.request.service;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.erdc.isup.supportbot.common.enumeration.RequestType;
import ru.erdc.isup.supportbot.message.service.DialogService;
import ru.erdc.isup.supportbot.request.dto.AdminRequestDetailsReadDto;
import ru.erdc.isup.supportbot.request.dto.AdminRequestListReadDto;
import ru.erdc.isup.supportbot.request.dto.RequestReadDto;
import ru.erdc.isup.supportbot.request.enumeration.RequestStatus;

/** Композиция операций специалиста с подтверждёнными записями и историей диалога. */
@Service
@RequiredArgsConstructor
public class AdminRequestService {
    private final RequestService requestService;
    private final DialogService dialogService;
    private final ReporterContactService reporterContactService;

    /** Возвращает только подтверждённые записи с заданными фильтрами. */
    public AdminRequestListReadDto list(RequestType type, RequestStatus status) {
        return new AdminRequestListReadDto(requestService.listConfirmed(type, status));
    }

    /** Возвращает подтверждённую редакцию и полную историю её диалога. */
    public AdminRequestDetailsReadDto read(UUID id) {
        RequestReadDto request = requestService.readConfirmed(id);
        return new AdminRequestDetailsReadDto(request, dialogService.readMessagesForAdmin(request.dialogId()),
                reporterContactService.find(request.reporterKeycloakId()));
    }

    /** Меняет только рабочий статус существующей записи. */
    public RequestReadDto changeStatus(UUID id, RequestStatus status) {
        return requestService.changeStatus(id, status);
    }
}
