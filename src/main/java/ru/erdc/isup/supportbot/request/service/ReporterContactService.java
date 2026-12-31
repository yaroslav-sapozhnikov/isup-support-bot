package ru.erdc.isup.supportbot.request.service;

import feign.FeignException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.erdc.isup.current.dto.ClientUserDto;
import ru.erdc.isup.supportbot.request.dto.ReporterContactReadDto;
import ru.erdc.isup.supportbot.request.enumeration.ReporterContactStatus;
import ru.erdc.isup.supportbot.security.client.CurrentDataFeignClient;

/** Получает email владельца обращения из профиля ИСУП. */
@Service
@RequiredArgsConstructor
public class ReporterContactService {
    private final CurrentDataFeignClient currentDataFeignClient;

    /** Возвращает контакт либо безопасную причину его отсутствия без сбоя карточки. */
    public ReporterContactReadDto find(String reporterKeycloakId) {
        UUID reporterId;
        try {
            reporterId = UUID.fromString(reporterKeycloakId);
        } catch (IllegalArgumentException | NullPointerException exception) {
            return unavailable();
        }
        try {
            ClientUserDto user = currentDataFeignClient.getUserByKeycloakId(reporterId);
            if (user == null) {
                return unavailable();
            }
            return user.getEmail() == null || user.getEmail().isBlank()
                    ? new ReporterContactReadDto(null, ReporterContactStatus.NOT_PROVIDED)
                    : new ReporterContactReadDto(user.getEmail(), ReporterContactStatus.AVAILABLE);
        } catch (FeignException exception) {
            return unavailable();
        }
    }

    private ReporterContactReadDto unavailable() {
        return new ReporterContactReadDto(null, ReporterContactStatus.UNAVAILABLE);
    }
}
