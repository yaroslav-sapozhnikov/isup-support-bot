package ru.erdc.isup.supportbot.ai.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import feign.Feign;
import feign.Retryer;
import feign.jackson.JacksonDecoder;
import feign.jackson.JacksonEncoder;
import org.springframework.cloud.openfeign.support.SpringMvcContract;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import ru.erdc.isup.supportbot.ai.client.CloudRuFeignClient;
import ru.erdc.isup.supportbot.common.config.SupportBotProperties;

/** Собирает Feign-клиент Cloud с Bearer и нормализованным корнем API. */
@Configuration
@Profile("!test")
public class CloudRuFeignConfig {

    /** Создаёт клиент без автоматических повторов и журналирования запросов. */
    @Bean
    public CloudRuFeignClient cloudRuFeignClient(SupportBotProperties properties, ObjectMapper objectMapper) {
        SupportBotProperties.CloudRu cloud = properties.getCloudRu();
        return Feign.builder()
                .contract(new SpringMvcContract())
                .encoder(new JacksonEncoder(objectMapper))
                .decoder(new JacksonDecoder(objectMapper))
                .requestInterceptor(template -> {
                    template.header("Authorization", "Bearer " + cloud.getApiKey());
                    template.removeHeader("Content-Type");
                    template.header("Content-Type", "application/json");
                })
                .retryer(Retryer.NEVER_RETRY)
                .target(CloudRuFeignClient.class, apiRoot(cloud.getBaseUrl()));
    }

    /** Возвращает корень API без завершающего слэша и суффикса /v1. */
    static String apiRoot(String baseUrl) {
        String normalized = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        return normalized.endsWith("/v1") ? normalized.substring(0, normalized.length() - 3) : normalized;
    }
}
