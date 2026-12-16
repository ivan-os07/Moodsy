package ru.urfu.config;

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
     * Токен для доступа; {@code null}, если не задан
     */
    private final String botToken;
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
                ? null
                : token.trim();
    }
    /**
     * Возвращает токен Discord-бота.
     *
     * @return {@link Optional} с токеном или пустой {@link Optional}, если токен не задан
     */
    public Optional<String> getBotToken() {
        return Optional.ofNullable(botToken);
    }
}
