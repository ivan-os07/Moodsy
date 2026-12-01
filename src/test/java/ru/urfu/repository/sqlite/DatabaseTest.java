package ru.urfu.repository.sqlite;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.urfu.model.MoodEntry;
import ru.urfu.model.PlatformIdentity;
import ru.urfu.model.PlatformType;
import ru.urfu.model.Sphere;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Тестируем хранение данных в файловой базе данных и в памяти
 */
class DatabaseTest {

    /**
     * Тестовая идентичность пользователя в Telegram
     */
    private final PlatformIdentity telegram =
            new PlatformIdentity(PlatformType.TELEGRAM, "tg-1");

    /**
     * Тестовая запись о настроении
     */
    private final MoodEntry entry =
            new MoodEntry(
                    LocalDateTime.of(2026, 1, 1, 12, 0), 6,
                    Sphere.REST, "заметка"
            );

    /**
     * Временная директория для файловой базы данных
     */
    @TempDir
    Path tempDir;

    /**
     * Тестируем сохранение данных в файловой базе данных после повторного открытия
     */
    @Test
    void testFileDatabaseKeepsDataAfterReopening() {
        Path file = tempDir.resolve("nested").resolve("test.db");
        UUID userId;

        try (Database first = new Database(file)) {
            userId = new SqliteUserRepository(first).getOrCreate(telegram).getId();
            new SqliteMoodRepository(first).save(userId, entry);
        }

        try (Database second = new Database(file)) {
            Assertions.assertEquals(
                    userId,
                    new SqliteUserRepository(second).getOrCreate(telegram).getId()
            );
            Assertions.assertEquals(
                    List.of(entry),
                    new SqliteMoodRepository(second).findLast(userId, 10)
            );
        }
    }

    /**
     * Тестируем сохранение данных в оперативной памяти между операциями.
     */
    @Test
    void testInMemoryDatabaseKeepsDataBetweenOperations() {
        try (Database database = new Database()) {
            UUID userId = new SqliteUserRepository(database).getOrCreate(telegram).getId();
            new SqliteMoodRepository(database).save(userId, entry);

            Assertions.assertEquals(
                    userId,
                    new SqliteUserRepository(database).getOrCreate(telegram).getId()
            );
            Assertions.assertEquals(
                    List.of(entry),
                    new SqliteMoodRepository(database).findLast(userId, 10)
            );
        }
    }

    /**
     * Тестируем изолированность разных баз данных в оперативной памяти
     */
    @Test
    void testInMemoryDatabasesAreIsolated() {
        try (Database first = new Database();
             Database second = new Database()) {
            new SqliteUserRepository(first).getOrCreate(telegram);

            Assertions.assertTrue(
                    new SqliteUserRepository(second)
                            .findByPlatformIdentity(telegram)
                            .isEmpty()
            );
        }
    }


    /**
     * Тестируем откат транзакции при возникновении исключения.
     */
    @Test
    void testFailedTransactionIsRolledBack() {
        try (Database database = new Database()) {
            SqliteUserRepository users = new SqliteUserRepository(database);
            UUID userId = UUID.randomUUID();

            IllegalStateException exception = Assertions.assertThrows(
                    IllegalStateException.class,
                    () -> database.inTransaction(connection -> {
                        try (PreparedStatement statement =
                                     connection.prepareStatement("""
                                         
                                             INSERT INTO users (id, created_at)
                                         VALUES (?, strftime(
                                             '%Y-%m-%dT%H:%M:%f',
                                             'now',
                                             '+3 hours'
                                         ))
                                         """)) {
                            statement.setString(1, userId.toString());
                            statement.executeUpdate();
                        }

                        throw new IllegalStateException("сбой после вставки");
                    })
            );

            Assertions.assertEquals("сбой после вставки", exception.getMessage());
            Assertions.assertTrue(users.findById(userId).isEmpty());

            int count = database.read(connection -> {
                try (Statement statement = connection.createStatement();
                     ResultSet resultSet =
                             statement.executeQuery("SELECT COUNT(*) FROM users")) {
                    resultSet.next();
                    return resultSet.getInt(1);
                }
            });

            Assertions.assertEquals(0, count);
        }
    }
}
