package ru.erdc.isup.supportbot.message.mapping;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import ru.erdc.isup.supportbot.message.dto.FeedbackReadDto;
import ru.erdc.isup.supportbot.message.model.Feedback;

/** Преобразует сохранённую оценку в DTO истории. */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface FeedbackMapper {
    /** Возвращает оценку с идентификатором сообщения из составного ключа. */
    @Mapping(target = "messageId", source = "id.messageId")
    FeedbackReadDto toReadDto(Feedback source);
}
