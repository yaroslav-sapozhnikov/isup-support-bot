package ru.erdc.isup.supportbot.request.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.erdc.isup.supportbot.ai.model.record.RequestData;
import ru.erdc.isup.supportbot.common.enumeration.ErrorCode;
import ru.erdc.isup.supportbot.common.enumeration.RequestType;
import ru.erdc.isup.supportbot.common.exception.RequestIdConflictException;
import ru.erdc.isup.supportbot.common.exception.RequestOperationException;
import ru.erdc.isup.supportbot.common.util.StringUtils;
import ru.erdc.isup.supportbot.message.model.Dialog;
import ru.erdc.isup.supportbot.message.model.Message;
import ru.erdc.isup.supportbot.message.repository.DialogRepository;
import ru.erdc.isup.supportbot.request.dto.RequestConfirmDto;
import ru.erdc.isup.supportbot.request.dto.RequestReadDto;
import ru.erdc.isup.supportbot.request.dto.RequestUpdateDto;
import ru.erdc.isup.supportbot.request.enumeration.RequestStatus;
import ru.erdc.isup.supportbot.request.mapping.RequestMapper;
import ru.erdc.isup.supportbot.request.model.Request;
import ru.erdc.isup.supportbot.request.model.record.DraftGeneration;
import ru.erdc.isup.supportbot.request.model.record.RequestCriteria;
import ru.erdc.isup.supportbot.request.repository.RequestRepository;

/** Предметные и транзакционные операции черновиков и подтверждённых обращений. */
@Service
@RequiredArgsConstructor
public class RequestService {
    private final RequestRepository requestRepository;
    private final RequestMapper requestMapper;
    private final DialogRepository dialogRepository;
    private final RequestFilterService requestFilterService;

    /** Создаёт FORMING в транзакции финализации диалога; REFUSE не меняет БД. */
    @Transactional
    public Request createGenerated(Dialog dialog, DraftGeneration generation, Message sourceMessage) {
        if (generation.data() == null) {
            return null;
        }
        return requestRepository.save(Request.forming(generation.type(), dialog.getId(), sourceMessage.getId(),
                dialog.getOwnerKeycloakId(), generation.data(), Instant.now()));
    }

    /** Возвращает единственное обращение уже проверенного владельцем диалога либо {@code null}. */
    @Transactional(readOnly = true)
    public RequestReadDto readOwned(UUID dialogId) {
        return requestRepository.findByDialogId(dialogId).map(requestMapper::toReadDto).orElse(null);
    }

    /** Сохраняет полную ручную редакцию с optimistic revision. */
    @Transactional
    public RequestReadDto update(String ownerId, UUID id, RequestUpdateDto request) {
        UUID dialogId = requestRepository.findDialogIdById(id)
                .orElseThrow(() -> new RequestOperationException(ErrorCode.DRAFT_NOT_FOUND));
        ownedForUpdate(dialogId, ownerId);
        Request entity = requestRepository.findOwnedForUpdate(id, ownerId)
                .orElseThrow(() -> new RequestOperationException(ErrorCode.DRAFT_NOT_FOUND));
        RequestData data = normalize(requestMapper.toData(request));
        requireWritable(entity.getStatus());
        if (entity.getRevision() != request.revision()) {
            if (entity.data().equals(data)) {
                return requestMapper.toReadDto(entity);
            }
            throw new RequestOperationException(ErrorCode.DRAFT_REVISION_CONFLICT);
        }
        entity.applyManual(data);
        Request stored = requestRepository.saveAndFlush(entity);
        return requestMapper.toReadDto(stored);
    }

    /** Подтверждает редакцию либо возвращает её прежнее состояние при точном повторе. */
    @Transactional
    public RequestReadDto confirm(String ownerId, UUID id, RequestConfirmDto request) {
        UUID dialogId = requestRepository.findDialogIdById(id)
                .orElseThrow(() -> new RequestOperationException(ErrorCode.DRAFT_NOT_FOUND));
        ownedForUpdate(dialogId, ownerId);
        Request entity = requestRepository.findOwnedForUpdate(id, ownerId)
                .orElseThrow(() -> new RequestOperationException(ErrorCode.DRAFT_NOT_FOUND));
        if (entity.getStatus() != RequestStatus.FORMING) {
            requireConfirmedRevision(entity.getRevision(), request);
            return requestMapper.toReadDto(entity);
        }
        requireWritable(entity.getStatus(), entity.getRevision(), request.revision());
        if (StringUtils.isBlank(entity.getTitle()) || StringUtils.isBlank(entity.getDescription())) {
            throw new RequestOperationException(ErrorCode.DRAFT_INCOMPLETE);
        }
        entity.confirm(nextNumber(entity.getRequestType()), Instant.now().truncatedTo(ChronoUnit.MICROS));
        Request stored = requestRepository.saveAndFlush(entity);
        return requestMapper.toReadDto(stored);
    }

    /** Возвращает только подтверждённые записи с необязательными типом и рабочим статусом. */
    @Transactional(readOnly = true)
    public List<RequestReadDto> listConfirmed(RequestType type, RequestStatus status) {
        if (status == RequestStatus.FORMING) {
            throw new RequestOperationException(ErrorCode.VALIDATION_ERROR);
        }
        return requestFilterService.findAll(new RequestCriteria(type, status)).stream()
                .map(requestMapper::toReadDto).toList();
    }

    /** Читает только подтверждённую запись Admin API. */
    @Transactional(readOnly = true)
    public RequestReadDto readConfirmed(UUID id) {
        return requestRepository.findByIdAndStatusNot(id, RequestStatus.FORMING)
                .map(requestMapper::toReadDto)
                .orElseThrow(() -> new RequestOperationException(ErrorCode.REQUEST_NOT_FOUND));
    }

    /** Меняет рабочий статус подтверждённой записи без AI и почтовых действий. */
    @Transactional
    public RequestReadDto changeStatus(UUID id, RequestStatus status) {
        if (status == null || status == RequestStatus.FORMING) {
            throw new RequestOperationException(ErrorCode.VALIDATION_ERROR);
        }
        Request entity = requestRepository.findConfirmedForUpdate(id)
                .orElseThrow(() -> new RequestOperationException(ErrorCode.REQUEST_NOT_FOUND));
        entity.changeStatus(status);
        Request stored = requestRepository.saveAndFlush(entity);
        return requestMapper.toReadDto(stored);
    }

    private Dialog ownedForUpdate(UUID dialogId, String ownerId) {
        return dialogRepository.findOwnedForUpdate(dialogId, ownerId)
                .orElseThrow(() -> new RequestOperationException(ErrorCode.DRAFT_NOT_FOUND));
    }

    private void requireWritable(RequestStatus status, int currentRevision, int requestedRevision) {
        requireWritable(status);
        if (currentRevision != requestedRevision) {
            throw new RequestOperationException(ErrorCode.DRAFT_REVISION_CONFLICT);
        }
    }

    private void requireWritable(RequestStatus status) {
        if (status != RequestStatus.FORMING) {
            throw new RequestOperationException(ErrorCode.DRAFT_NOT_FORMING);
        }
    }

    private void requireConfirmedRevision(int currentRevision, RequestConfirmDto request) {
        if (currentRevision != request.revision()) {
            throw new RequestIdConflictException();
        }
    }

    private String nextNumber(RequestType type) {
        Long value = type == RequestType.BUG_REPORT
                ? requestRepository.nextBugNumber() : requestRepository.nextEscalationNumber();
        String prefix = type == RequestType.BUG_REPORT ? "BUG" : "ESC";
        return prefix + "-" + String.format(java.util.Locale.ROOT, "%06d", value);
    }

    private RequestData normalize(RequestData data) {
        return new RequestData(StringUtils.trimToNull(data.title()), StringUtils.trimToNull(data.description()));
    }
}
