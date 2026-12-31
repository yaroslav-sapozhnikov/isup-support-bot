package ru.erdc.isup.supportbot.security.config;

import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Configuration;

/** Подключает Feign-клиент current-data для контакта автора обращения. */
@Configuration
@EnableFeignClients(basePackages = "ru.erdc.isup.supportbot.security.client")
public class CurrentDataFeignConfig {
}
