package ru.urfu.repository.sqlite;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.urfu.model.PlatformIdentity;
import ru.urfu.model.PlatformType;
import ru.urfu.model.User;

import java.util.List;
import java.util.UUID;

/**
 * Тестируем хранение пользователей и их платформ в SQLite.
 */
class SqliteUserRepositoryTest {

    /**
     * Тестовый аккаунт Telegram.
     */
    private final PlatformIdentity telegram =
            new PlatformIdentity(PlatformType.TELEGRAM, "telegram-123");

    /**
     * Тестовый аккаунт Discord.
     */
    private final PlatformIdentity discord =
            new PlatformIdentity(PlatformType.DISCORD, "discord-456");

    /**
     * Другой аккаунт Telegram.
     */
    private final PlatformIdentity otherTelegram =
            new PlatformIdentity(PlatformType.TELEGRAM, "telegram-456");

    /**
     * База данных для тестирования.
     */
    private Database database;

    /**
     * Репозиторий пользователей.
     */
    private SqliteUserRepository repository;

    /**
     * Тестируем подготовку базы данных и репозитория.
     */
    @BeforeEach
    void testSetUp() {
        database = new Database();
        repository = new SqliteUserRepository(database);
    }

    /**
     * Тестируем закрытие базы данных после каждого теста.
     */
    @AfterEach
    void testTearDown() {
        database.close();
    }

    /**
     * Тестируем получение пустого результата для неизвестного пользователя.
     */
    @Test
    void testFindReturnsEmptyWhenNoUser() {
        Assertions.assertTrue(
                repository.findById(UUID.randomUUID()).isEmpty()
        );

        Assertions.assertTrue(
                repository.findByPlatformIdentity(telegram).isEmpty()
        );
    }

    /**
     * Тестируем создание пользователя и повторное получение существующего аккаунта.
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
                repository.findById(user.getId()).orElseThrow().getId()
        );

        Assertions.assertEquals(
                user.getId(),
                repository.findByPlatformIdentity(telegram).orElseThrow().getId()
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
     * Тестируем привязку второго аккаунта другой платформы к пользователю.
     */
    @Test
    void testAddPlatformIdentityLinksSecondPlatform() {
        User user = repository.getOrCreate(telegram);

        User updated = repository.addPlatformIdentity(user.getId(), discord);

        Assertions.assertEquals(
                List.of(telegram, discord),
                updated.getPlatforms()
        );

        Assertions.assertEquals(
                user.getId(),
                repository.findByPlatformIdentity(discord).orElseThrow().getId()
        );
    }

    /**
     * Тестируем повторную привязку уже привязанного аккаунта.
     */
    @Test
    void testAddSameIdentityTwiceIsNoOp() {
        User user = repository.getOrCreate(telegram);
        repository.addPlatformIdentity(user.getId(), discord);

        User again = repository.addPlatformIdentity(user.getId(), discord);

        Assertions.assertEquals(
                List.of(telegram, discord),
                again.getPlatforms()
        );
    }

    /**
     * Тестируем отказ от привязки второго аккаунта той же платформы.
     */
    @Test
    void testAddDifferentAccountOnSamePlatformIsRejected() {
        User user = repository.getOrCreate(telegram);

        IllegalStateException exception = Assertions.assertThrows(
                IllegalStateException.class,
                () -> repository.addPlatformIdentity(user.getId(), otherTelegram)
        );

        Assertions.assertEquals(
                "У пользователя уже привязан аккаунт на платформе" + otherTelegram.platform(),
                exception.getMessage()
        );

        Assertions.assertTrue(
                repository.findByPlatformIdentity(otherTelegram).isEmpty()
        );

        Assertions.assertEquals(
                List.of(telegram),
                repository.findById(user.getId()).orElseThrow().getPlatforms()
        );
    }

    /**
     * Тестируем отказ от привязки аккаунта, уже принадлежащего другому пользователю.
     */
    @Test
    void testAddIdentityOwnedByAnotherUserIsRejected() {
        User first = repository.getOrCreate(telegram);
        User second = repository.getOrCreate(discord);

        IllegalStateException exception = Assertions.assertThrows(
                IllegalStateException.class,
                () -> repository.addPlatformIdentity(second.getId(), telegram)
        );

        Assertions.assertEquals(
                "Аккаунт платформы уже привязан к другому пользователю",
                exception.getMessage()
        );

        Assertions.assertEquals(
                first.getId(),
                repository.findByPlatformIdentity(telegram).orElseThrow().getId()
        );
    }

    /**
     * Тестируем отказ от привязки аккаунта к неизвестному пользователю.
     */
    @Test
    void testAddIdentityToUnknownUserIsRejected() {
        UUID unknownUserId = UUID.randomUUID();

        IllegalArgumentException exception = Assertions.assertThrows(
                IllegalArgumentException.class,
                () -> repository.addPlatformIdentity(unknownUserId, telegram)
        );

        Assertions.assertEquals(
                "Пользователь не найден" + unknownUserId,
                exception.getMessage()
        );
    }

    /**
     * Тестируем отклонение null вместо обязательных аргументов.
     */
    @Test
    void testMethodsRejectNull() {
        NullPointerException findByIdException = Assertions.assertThrows(
                NullPointerException.class,
                () -> repository.findById(null)
        );
        Assertions.assertEquals(
                "id не может быть null",
                findByIdException.getMessage()
        );

        NullPointerException findByIdentityException = Assertions.assertThrows(
                NullPointerException.class,
                () -> repository.findByPlatformIdentity(null)
        );
        Assertions.assertEquals(
                "identity не может быть null",
                findByIdentityException.getMessage()
        );

        NullPointerException getOrCreateException = Assertions.assertThrows(
                NullPointerException.class,
                () -> repository.getOrCreate(null)
        );
        Assertions.assertEquals(
                "identity не может быть null",
                getOrCreateException.getMessage()
        );

        NullPointerException nullUserIdException = Assertions.assertThrows(
                NullPointerException.class,
                () -> repository.addPlatformIdentity(null, telegram)
        );
        Assertions.assertEquals(
                "userId не может быть null",
                nullUserIdException.getMessage()
        );

        NullPointerException nullIdentityException = Assertions.assertThrows(
                NullPointerException.class,
                () -> repository.addPlatformIdentity(UUID.randomUUID(), null)
        );
        Assertions.assertEquals(
                "identity не может быть null",
                nullIdentityException.getMessage()
        );
    }
}