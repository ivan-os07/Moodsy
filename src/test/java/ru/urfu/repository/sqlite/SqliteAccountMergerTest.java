package ru.urfu.repository.sqlite;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.urfu.model.MoodEntry;
import ru.urfu.model.PlatformIdentity;
import ru.urfu.model.PlatformType;
import ru.urfu.model.Sphere;
import ru.urfu.model.User;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Тестируем слияние аккаунтов в SQLite
 */
class SqliteAccountMergerTest {

    /**
     * Идентификатор Telegram владельца аккаунта
     */
    private final PlatformIdentity ownerTelegram =
            new PlatformIdentity(PlatformType.TELEGRAM, "tg-1");

    /**
     * Идентификатор Telegram другого пользователя
     */
    private final PlatformIdentity otherTelegram =
            new PlatformIdentity(PlatformType.TELEGRAM, "tg-2");

    /**
     * Идентификатор Discord присоединяемого аккаунта
     */
    private final PlatformIdentity joiningDiscord =
            new PlatformIdentity(PlatformType.DISCORD, "ds-1");

    /**
     * База данных для тестирования
     */
    private Database database;

    /**
     * Репозиторий пользователей
     */
    private SqliteUserRepository userRepository;

    /**
     * Репозиторий записей настроения
     */
    private SqliteMoodRepository moodRepository;

    /**
     * Сервис слияния аккаунтов
     */
    private SqliteAccountMerger accountMerger;

    /**
     * Тестируем подготовку базы данных и репозиториев
     */
    @BeforeEach
    void testSetUp() {
        database = new Database();
        userRepository = new SqliteUserRepository(database);
        moodRepository = new SqliteMoodRepository(database);
        accountMerger = new SqliteAccountMerger(database);
    }

    /**
     * Тестируем закрытие базы данных после каждого теста
     */
    @AfterEach
    void testTearDown() {
        database.close();
    }

    /**
     * Тестируем создание записи настроения
     *
     * @param day день записи
     * @return запись настроения
     */
    private MoodEntry createEntry(int day) {
        return new MoodEntry(
                LocalDateTime.of(2026, 2, day, 10, 0),
                5,
                Sphere.SOCIAL,
                ""
        );
    }

    /**
     * Тестируем перенос платформ и записей к владельцу с удалением присоединяемого пользователя
     */
    @Test
    void testMergeMovesPlatformsAndEntriesToOwnerAndDeletesJoiningUser() {
        User owner = userRepository.getOrCreate(ownerTelegram);
        User joining = userRepository.getOrCreate(joiningDiscord);

        moodRepository.save(owner.getId(), createEntry(1));
        moodRepository.save(joining.getId(), createEntry(2));

        Assertions.assertTrue(
                accountMerger.merge(owner.getId(), joining.getId())
        );

        Assertions.assertTrue(
                userRepository.findById(joining.getId()).isEmpty()
        );

        Assertions.assertEquals(
                List.of(ownerTelegram, joiningDiscord),
                userRepository.findById(owner.getId()).orElseThrow().getPlatforms()
        );

        Assertions.assertEquals(
                owner.getId(),
                userRepository.findByPlatformIdentity(joiningDiscord)
                        .orElseThrow()
                        .getId()
        );

        Assertions.assertIterableEquals(
                List.of(createEntry(2), createEntry(1)),
                moodRepository.findLast(owner.getId(), 10)
        );

        Assertions.assertTrue(
                moodRepository.findLast(joining.getId(), 10).isEmpty()
        );
    }

    /**
     * Тестируем отказ от слияния аккаунтов с одинаковой платформой без изменения данных
     */
    @Test
    void testMergeWithSamePlatformReturnsFalseAndChangesNothing() {
        User owner = userRepository.getOrCreate(ownerTelegram);
        User joining = userRepository.getOrCreate(otherTelegram);

        moodRepository.save(joining.getId(), createEntry(3));

        Assertions.assertFalse(
                accountMerger.merge(owner.getId(), joining.getId())
        );

        Assertions.assertTrue(
                userRepository.findById(joining.getId()).isPresent()
        );

        Assertions.assertIterableEquals(
                List.of(createEntry(3)),
                moodRepository.findLast(joining.getId(), 10)
        );

        Assertions.assertTrue(
                moodRepository.findLast(owner.getId(), 10).isEmpty()
        );
    }

    /**
     * Тестируем отклонение слияния с неизвестными пользователями
     * и слияния аккаунта с самим собой
     */
    @Test
    void testMergeRejectsUnknownUsersAndSelfMerge() {
        User owner = userRepository.getOrCreate(ownerTelegram);
        UUID unknownUserId = UUID.randomUUID();

        IllegalArgumentException joiningException = Assertions.assertThrows(
                IllegalArgumentException.class,
                () -> accountMerger.merge(owner.getId(), unknownUserId)
        );
        Assertions.assertEquals(
                "Пользователь не найден" + unknownUserId,
                joiningException.getMessage()
        );

        IllegalArgumentException ownerException = Assertions.assertThrows(
                IllegalArgumentException.class,
                () -> accountMerger.merge(unknownUserId, owner.getId())
        );
        Assertions.assertEquals(
                "Пользователь не найден" + unknownUserId,
                ownerException.getMessage()
        );

        IllegalArgumentException selfMergeException = Assertions.assertThrows(
                IllegalArgumentException.class,
                () -> accountMerger.merge(owner.getId(), owner.getId())
        );
        Assertions.assertEquals(
                "Нельзя слить пользователя с самим собой",
                selfMergeException.getMessage()
        );
    }
}
