package ru.urfu.config;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Optional;

/**
 * Тестируем класс конфигурации Discord-бота:
 * проверяем получение и обработку секретного токена
 */
class DiscordConfigTest {

    /**
     * Тестируем получение токена, если переменная окружения задана
     */
    @Test
    void testGetBotTokenWithValidToken() {
        DiscordConfig config = new DiscordConfig(_ -> "valid_secret_token");

        Assertions.assertEquals(
                Optional.of("valid_secret_token"),
                config.getBotToken()
        );
    }

    /**
     * Тестируем возврат пустого Optional,
     * если переменная окружения отсутствует
     */
    @Test
    void testGetBotTokenWithNullToken() {
        DiscordConfig config = new DiscordConfig(_ -> null);

        Assertions.assertEquals(Optional.empty(), config.getBotToken());
    }

    /**
     * Тестируем возврат пустого Optional,
     * если переменная окружения содержит только пробелы
     */
    @Test
    void testGetBotTokenWithBlankToken() {
        DiscordConfig config = new DiscordConfig(_ -> "     ");

        Assertions.assertEquals(Optional.empty(), config.getBotToken());
    }

    /**
     * Тестируем удаление пробелов в начале и конце токена
     */
    @Test
    void testGetBotTokenTrimsWhitespace() {
        DiscordConfig config = new DiscordConfig(_ -> "  valid_secret_token  ");

        Assertions.assertEquals(
                Optional.of("valid_secret_token"),
                config.getBotToken()
        );
    }
}