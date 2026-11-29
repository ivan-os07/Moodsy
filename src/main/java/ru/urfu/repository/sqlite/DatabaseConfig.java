package ru.urfu.repository.sqlite;

import java.nio.file.Path;
import java.util.function.Function;

/**
 * Настройка базы данных
 * Путь к файлу SQLite берется из переменной окружения,
 * если не задана по умолчанию файл moodsy.db из текущей директории
 */
public class DatabaseConfig {
    /**
     * Название переменной окружения с путем к файлу бд
     */
    private static final String ENV_DB_PATH = "MOODSY_DB_PATH";
    /**
     * Путь по умолчанию
     */
    private static final String DEFAULT_PATH ="moodsy.db";
    /**
     * Путь к файлу бд
     */
    private final Path path;

    /**
     * Читает настройки из переменных окружения
     */
    public DatabaseConfig() {
        this(System::getenv);
    }
    /**
     * Читает настройки из переданного окружения
     * (для тестов)
     */
    public DatabaseConfig(Function<String, String> env) {
        String value = env.apply(ENV_DB_PATH);
        this.path = Path.of(value == null || value.isBlank() ? DEFAULT_PATH : value.trim());
    }
    /**
     * Возвращает путь к бд
     * @return путь к файлу
     */
    public Path getPath() {
        return path;
    }
}
