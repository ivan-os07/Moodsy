package ru.urfu.config;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

/**
 * Тестируем получение пути к базе данных из конфигурации
 */
class DatabaseConfigTest {

    /**
     * Тестируем использование пути по умолчанию, если переменная окружения отсутствует
     */
    @Test
    void testUsesDefaultPathWhenVariableIsMissing() {
        Assertions.assertEquals(
                Path.of("moodsy.db"),
                new DatabaseConfig(_ -> null).getPath()
        );
    }

    /**
     * Тестируем использование пути по умолчанию, если переменная окружения пуста
     */
    @Test
    void testUsesDefaultPathWhenVariableIsBlank() {
        Assertions.assertEquals(
                Path.of("moodsy.db"),
                new DatabaseConfig(_ -> "   ").getPath()
        );
    }

    /**
     * Тестируем использование пути из переменной окружения
     */
    @Test
    void testUsesPathFromVariable() {
        Assertions.assertEquals(
                Path.of("data/my.db"),
                new DatabaseConfig(_ -> "data/my.db").getPath()
        );
    }
}
