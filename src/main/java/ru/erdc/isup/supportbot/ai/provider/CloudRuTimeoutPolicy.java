package ru.erdc.isup.supportbot.ai.provider;

import feign.Request;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;
import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;

/** Ограничивает каждый Feign-вызов настройками и оставшимся deadline. */
@Component
@RequiredArgsConstructor
public class CloudRuTimeoutPolicy {
    private final SupportBotProperties properties;

    /** Создаёт тайм-ауты соединения и чтения без продления общего deadline. */
    public Request.Options options(Duration remaining, Duration configuredRead) {
        Duration timeout = minimum(configuredRead, remaining);
        if (timeout.isZero() || timeout.isNegative()) {
            throw new ProviderException(ProviderErrorCode.PROVIDER_UNAVAILABLE);
        }
        int readMillis = millis(timeout);
        int connectMillis = millis(minimum(properties.getAi().getConnectTimeout(), timeout));
        return new Request.Options(connectMillis, TimeUnit.MILLISECONDS,
                readMillis, TimeUnit.MILLISECONDS, false);
    }

    private Duration minimum(Duration first, Duration second) {
        return first.compareTo(second) <= 0 ? first : second;
    }

    private int millis(Duration timeout) {
        return Math.toIntExact(Math.max(1, timeout.toMillis()));
    }
}
