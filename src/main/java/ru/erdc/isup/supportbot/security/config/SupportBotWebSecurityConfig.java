package ru.erdc.isup.supportbot.security.config;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.util.matcher.RequestMatcher;
import ru.erdc.isup.security.config.WebSecurityConfig;

/** Конфигурация проверки principal и JWT сервиса. */
@Configuration
@EnableWebSecurity
public class SupportBotWebSecurityConfig extends WebSecurityConfig {

    /** Использует общие правила сопоставления запросов без дополнений. */
    @Override
    protected RequestMatcher[] additionalMatchers() {
        return new RequestMatcher[]{};
    }

    /** Возвращает 401 без тела при отсутствии аутентификации. */
    @Override
    protected void additionalSettings(HttpSecurity http) {
        http.exceptionHandling(exceptionHandling -> exceptionHandling.authenticationEntryPoint(
                (request, response, exception) -> response.setStatus(HttpServletResponse.SC_UNAUTHORIZED)));
    }
}
