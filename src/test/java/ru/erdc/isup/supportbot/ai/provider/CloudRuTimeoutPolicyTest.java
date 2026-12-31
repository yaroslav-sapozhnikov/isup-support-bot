package ru.erdc.isup.supportbot.ai.provider;

import feign.Request;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;
import ru.erdc.isup.supportbot.common.enumeration.ProviderErrorCode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CloudRuTimeoutPolicyTest {

    @Test
    void optionsUseRemainingDeadlineForReadAndConnectTimeouts() {
        SupportBotProperties properties = new SupportBotProperties();
        properties.getAi().setConnectTimeout(Duration.ofMillis(100));
        CloudRuTimeoutPolicy policy = new CloudRuTimeoutPolicy(properties);

        Request.Options first = policy.options(Duration.ofMillis(300), Duration.ofMillis(500));
        Request.Options second = policy.options(Duration.ofMillis(50), Duration.ofMillis(500));

        assertEquals(100, first.connectTimeoutMillis());
        assertEquals(300, first.readTimeoutMillis());
        assertEquals(50, second.connectTimeoutMillis());
        assertEquals(50, second.readTimeoutMillis());
    }

    @Test
    void expiredDeadlineIsRejectedBeforeHttpCall() {
        CloudRuTimeoutPolicy policy = new CloudRuTimeoutPolicy(new SupportBotProperties());

        ProviderException exception = assertThrows(ProviderException.class,
                () -> policy.options(Duration.ZERO, Duration.ofSeconds(1)));

        assertEquals(ProviderErrorCode.PROVIDER_UNAVAILABLE, exception.errorCode());
    }
}
