package ru.erdc.isup.supportbot.request.mapping;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import ru.erdc.isup.supportbot.ai.model.record.RequestData;
import ru.erdc.isup.supportbot.request.dto.RequestReadDto;
import ru.erdc.isup.supportbot.request.dto.RequestUpdateDto;
import ru.erdc.isup.supportbot.request.model.Request;

/** Преобразует обращение между сущностью, содержимым и DTO. */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface RequestMapper {
    /** Возвращает общий DTO обращения. */
    @Mapping(target = "type", source = "requestType")
    RequestReadDto toReadDto(Request source);

    /** Возвращает содержимое ручной редакции без регистрационных метаданных. */
    RequestData toData(RequestUpdateDto source);
}
