package ru.erdc.isup.supportbot.request.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.erdc.isup.supportbot.request.dto.RequestAnalyticsReadDto;
import ru.erdc.isup.supportbot.request.dto.RequestCountsReadDto;
import ru.erdc.isup.supportbot.request.repository.RequestAnalyticsProjection;
import ru.erdc.isup.supportbot.request.repository.RequestRepository;

/** Считает подтверждённые обращения за всё время и скользящие периоды. */
@Service
@RequiredArgsConstructor
public class RequestAnalyticsService {
    private final RequestRepository requestRepository;
    private final Clock clock;

    /** Возвращает девять показателей от одного момента расчёта. */
    @Transactional(readOnly = true)
    public RequestAnalyticsReadDto read() {
        Instant now = Instant.now(clock);
        RequestAnalyticsProjection counts = requestRepository.analytics(
                now.minus(24, ChronoUnit.HOURS), now.minus(30, ChronoUnit.DAYS));
        return new RequestAnalyticsReadDto(
                RequestCountsReadDto.of(counts.getAllBugReports(), counts.getAllEscalations()),
                RequestCountsReadDto.of(counts.getLast24BugReports(), counts.getLast24Escalations()),
                RequestCountsReadDto.of(counts.getLast30BugReports(), counts.getLast30Escalations()));
    }
}
