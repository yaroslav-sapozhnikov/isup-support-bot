package ru.erdc.isup.supportbot.request.controller;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.erdc.isup.supportbot.request.dto.RequestAnalyticsReadDto;
import ru.erdc.isup.supportbot.request.service.RequestAnalyticsService;

/** API простой аналитики подтверждённых обращений. */
@RestController
@RequiredArgsConstructor
public class RequestAnalyticsController {
    // Проверка служебных полномочий скрыта в публичной версии.
    private final RequestAnalyticsService requestAnalyticsService;

    /** Возвращает показатели за всё время, последние 24 часа и 30 дней. */
    @GetMapping("/admin/analytics/requests")
    @Operation(summary = "Получить количество обращений за три периода")
    public RequestAnalyticsReadDto read() {
        return requestAnalyticsService.read();
    }
}
