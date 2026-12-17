
package ru.urfu.repository.sqlite;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.urfu.model.PlatformIdentity;
import ru.urfu.model.PlatformType;
import ru.urfu.model.User;
import ru.urfu.service.link.AccountMerger;

import java.util.List;
import java.util.UUID;

/**
 * Тестируем хранение пользователей и связывание аккаунтов.
 */
class SqliteUserRepositoryTest {

    private final PlatformIdentity telegram =
            new PlatformIdentity(PlatformType.TELEGRAM, "telegram-123");
    private final PlatformIdentity discord =
            new PlatformIdentity(PlatformType.DISCORD, "discord-456");
    private final PlatformIdentity otherTelegram =
            new PlatformIdentity(PlatformType.TELEGRAM, "telegram-456");

    private Database database;
    private SqliteUserRepository repository;

    /**
     * Создает тестовую базу данных и репозиторий перед каждым тестом.
     */
    @BeforeEach
    void testSetUp() {
        database = new Database();
        repository = new SqliteUserRepository(database);
    }

    /**
     * Закрывает тестовую базу данных после каждого теста.
     */
    @AfterEach
    void testTearDown() {
        database.close();
    }

    /**
     * Тестируем получение пустого результата для неизвестного аккаунта.
     */
    @Test
    void testFindReturnsEmptyWhenNoUser() {
        Assertions.assertTrue(
                repository.findByPlatformIdentity(telegram).isEmpty()
        );
    }

    /**
     * Тестируем создание пользователя и повторное получение существующего.
     */
    @Test
    void testGetOrCreateCreatesUserOnce() {
        User user = repository.getOrCreate(telegram);

        Assertions.assertEquals(
                List.of(telegram),
                user.getPlatforms()
        );

        Assertions.assertEquals(
                user.getId(),
                repository.findByPlatformIdentity(telegram)
                        .orElseThrow()
                        .getId()
        );

        Assertions.assertEquals(
                user.getId(),
                repository.getOrCreate(telegram).getId()
        );

        Assertions.assertNotEquals(
                user.getId(),
                repository.getOrCreate(discord).getId()
        );
    }

    /**
     * Тестируем проверку существования пользователя.
     */
    @Test
    void testUserExists() {
        User user = repository.getOrCreate(telegram);

        Assertions.assertTrue(repository.userExists(user.getId()));
        Assertions.assertFalse(repository.userExists(UUID.randomUUID()));
    }

    /**
     * Тестируем отклонение null вместо обязательных аргументов.
     */
    @Test
    void testMethodsRejectNull() {
        NullPointerException findException = Assertions.assertThrows(
                NullPointerException.class,
                () -> repository.findByPlatformIdentity(null)
        );
        Assertions.assertEquals(
                "identity не может быть null",
                findException.getMessage()
        );

        NullPointerException getOrCreateException = Assertions.assertThrows(
                NullPointerException.class,
                () -> repository.getOrCreate(null)
        );
        Assertions.assertEquals(
                "identity не может быть null",
                getOrCreateException.getMessage()
        );

        NullPointerException userExistsException = Assertions.assertThrows(
                NullPointerException.class,
                () -> repository.userExists(null)
        );
        Assertions.assertEquals(
                "userId не может быть null",
                userExistsException.getMessage()
        );
    }

    /**
     * Тестируем создание связи между аккаунтами.
     */
    @Test
    void testMergeLinksAccounts() {
        User owner = repository.getOrCreate(telegram);
        User joining = repository.getOrCreate(discord);

        AccountMerger merger = repository;

        Assertions.assertTrue(
                merger.merge(owner.getId(), joining.getId())
        );

        User linkedUser = repository.findByPlatformIdentity(discord)
                .orElseThrow();

        Assertions.assertEquals(owner.getId(), linkedUser.getId());
        Assertions.assertEquals(
                List.of(telegram, discord),
                linkedUser.getPlatforms()
        );
    }

    /**
     * Тестируем отказ от повторного слияния уже связанных аккаунтов.
     */
    @Test
    void testMergeAlreadyLinkedAccountsReturnsFalse() {
        User owner = repository.getOrCreate(telegram);
        User joining = repository.getOrCreate(discord);

        AccountMerger merger = repository;

        Assertions.assertTrue(
                merger.merge(owner.getId(), joining.getId())
        );

        Assertions.assertFalse(
                merger.merge(owner.getId(), joining.getId())
        );
    }

    /**
     * Тестируем отказ от слияния аккаунтов с одинаковой платформой.
     */
    @Test
    void testMergeWithSamePlatformReturnsFalseAndChangesNothing() {
        User owner = repository.getOrCreate(telegram);
        User joining = repository.getOrCreate(otherTelegram);

        AccountMerger merger = repository;

        Assertions.assertFalse(
                merger.merge(owner.getId(), joining.getId())
        );

        Assertions.assertEquals(
                owner.getId(),
                repository.findByPlatformIdentity(telegram)
                        .orElseThrow()
                        .getId()
        );

        Assertions.assertEquals(
                joining.getId(),
                repository.findByPlatformIdentity(otherTelegram)
                        .orElseThrow()
                        .getId()
        );
    }

    /**
     * Тестируем отклонение слияния с неизвестными пользователями
     * и слияния аккаунта с самим собой.
     */
    @Test
    void testMergeRejectsUnknownUsersAndSelfMerge() {
        User owner = repository.getOrCreate(telegram);
        UUID unknownUserId = UUID.randomUUID();

        AccountMerger merger = repository;

        IllegalArgumentException joiningException = Assertions.assertThrows(
                IllegalArgumentException.class,
                () -> merger.merge(owner.getId(), unknownUserId)
        );
        Assertions.assertEquals(
                "Пользователь не найден: " + unknownUserId,
                joiningException.getMessage()
        );

        IllegalArgumentException ownerException = Assertions.assertThrows(
                IllegalArgumentException.class,
                () -> merger.merge(unknownUserId, owner.getId())
        );
        Assertions.assertEquals(
                "Пользователь не найден: " + unknownUserId,
                ownerException.getMessage()
        );

        IllegalArgumentException selfMergeException = Assertions.assertThrows(
                IllegalArgumentException.class,
                () -> merger.merge(owner.getId(), owner.getId())
        );
        Assertions.assertEquals(
                "Нельзя слить пользователя с самим собой",
                selfMergeException.getMessage()
        );
    }
}
