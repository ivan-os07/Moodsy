package ru.urfu.config;

import org.sqlite.SQLiteConfig;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;
import java.util.Properties;

/**
 * Загружает настройки базы данных из ресурсов приложения.
 */
public class DatabaseConfig {

    /**
     * Загруженные настройки.
     */
    private final Properties properties;

    /**
     * Загружает настройки из database.properties.
     *
     * @throws IllegalStateException если настройки не удалось загрузить
     */
    public DatabaseConfig() {
        properties = new Properties();

        try (InputStream input = getClass()
                .getClassLoader()
                .getResourceAsStream("database.properties")) {

            Objects.requireNonNull(input,
                    "Файл database.properties не найден");

            properties.load(input);

        } catch (IOException | NullPointerException e) {
            throw new IllegalStateException(
                    "Не удалось загрузить настройки БД", e
            );
        }
    }

    /**
     * Возвращает JDBC-адрес базы данных.
     *
     * @return JDBC-адрес
     */
    public String getUrl() {
        return Objects.requireNonNull(
                properties.getProperty("database.url"),
                "Не указан database.url"
        );
    }

    /**
     * Возвращает настройки подключения SQLite.
     *
     * @return настройки SQLite
     */
    public SQLiteConfig getSQLiteConfig() {
        SQLiteConfig config = new SQLiteConfig();

        config.enforceForeignKeys(
                Boolean.parseBoolean(properties.getProperty(
                        "database.foreign-keys", "true"
                ))
        );

        config.setBusyTimeout(Integer.parseInt(
                properties.getProperty("database.busy-timeout")
        ));

        config.setTransactionMode(
                SQLiteConfig.TransactionMode.valueOf(
                        properties.getProperty("database.transaction-mode")
                )
        );

        String journalMode = properties.getProperty("database.journal-mode");
        if (journalMode != null) {
            config.setJournalMode(
                    SQLiteConfig.JournalMode.valueOf(journalMode)
            );
        }

        String synchronous = properties.getProperty("database.synchronous");
        if (synchronous != null) {
            config.setSynchronous(
                    SQLiteConfig.SynchronousMode.valueOf(synchronous)
            );
        }

        return config;
    }
}