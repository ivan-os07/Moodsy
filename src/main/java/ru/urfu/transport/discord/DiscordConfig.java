package ru.urfu.transport.discord;

import java.util.Optional;
import java.util.function.Function;

/**
 * Настройка бота, берет токен
 * из окружения
 */
public class DiscordConfig {
    /**
     * Название переменной
     */
    private static final String ENV_DISCORD_TOKEN = "DISCORD_TOKEN";
    /**
     * Токен для доступа
     */
    private final Optional<String> botToken;
    /**
     * Читает настройки из OC
     */
    public DiscordConfig() {
        this(System::getenv);
    }
    /**
     * Читает настройки из окружения
     */
    public DiscordConfig(Function<String, String> envProvider) {
        String token = envProvider.apply(ENV_DISCORD_TOKEN);
        this.botToken = token == null || token.isBlank()
                ? Optional.empty()
                : Optional.of(token.trim());
    }
    /**
     * Возвращает токен Discord-бота
     */
    public Optional<String> getBotToken() {
        return botToken;
    }
}
