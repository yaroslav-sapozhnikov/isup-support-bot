package ru.erdc.isup.supportbot.message.mapping;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import ru.erdc.isup.supportbot.message.dto.DialogReadDto;
import ru.erdc.isup.supportbot.message.model.Dialog;

/** Преобразует диалог в DTO метаданных. */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface DialogMapper {
    /** Возвращает метаданные диалога с идентификатором из BaseEntity. */
    @Mapping(target = "dialogId", source = "id")
    DialogReadDto toReadDto(Dialog source);
}
