package ru.erdc.isup.supportbot;

import java.time.Clock;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;

/** Точка входа и общие beans сервиса поддержки. */
@SpringBootApplication
@ConfigurationPropertiesScan
public class SupportBotApplication {

    /**
     * Запускает приложение поддержки.
     * @param args Аргументы командной строки.
     */
    public static void main(String[] args) {
        SpringApplication.run(SupportBotApplication.class, args);
    }

    /**
     * Создаёт UTC-часы приложения.
     */
    @Bean
    Clock supportBotClock() {
        return Clock.systemUTC();
    }
}
