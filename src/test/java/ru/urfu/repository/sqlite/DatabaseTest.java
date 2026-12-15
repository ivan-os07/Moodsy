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
            Assertions.assertFalse(users.userExists(userId));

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
