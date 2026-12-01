package ru.urfu.repository.sqlite;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.urfu.model.MoodEntry;
import ru.urfu.model.PlatformIdentity;
import ru.urfu.model.PlatformType;
import ru.urfu.model.Sphere;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Тестируем хранение записей настроения в SQLite
 */
class SqliteMoodRepositoryTest {

    /**
     * База данных в оперативной памяти
     */
    private Database database;

    /**
     * Репозиторий пользователей
     */
    private SqliteUserRepository users;

    /**
     * Репозиторий записей настроения
     */
    private SqliteMoodRepository repository;

    /**
     * Идентификатор пользователя
     */
    private UUID userId;

    /**
     * Подготовка базы данных и репозиториев перед каждым тестом.
     */
    @BeforeEach
    void testSetUp() {
        database = new Database();
        users = new SqliteUserRepository(database);
        repository = new SqliteMoodRepository(database);
        userId = users.getOrCreate(
                new PlatformIdentity(PlatformType.TELEGRAM, "tg-1")
        ).getId();
    }

    /**
     * Тестируем закрытие базы данных после каждого теста.
     */
    @AfterEach
    void testTearDown() {
        database.close();
    }

    /**
     * Тестируем создание записи настроения для заданного дня и оценки.
     *
     * @param day   день записи
     * @param score оценка настроения
     * @return запись настроения
     */
    private MoodEntry testEntry(int day, int score) {
        return new MoodEntry(
                LocalDateTime.of(2026, 1, day, 12, 0),
                score,
                Sphere.WORK,
                "заметка " + day
        );
    }

    /**
     * Тестируем сохранение и чтение записи со всеми полями.
     */
    @Test
    void testSavedEntryIsReadBackWithAllFields() {
        MoodEntry saved = new MoodEntry(
                LocalDateTime.of(2026, 1, 5, 9, 30, 15, 123_456_789),
                7,
                Sphere.HEALTH,
                "ok"
        );

        repository.save(userId, saved);

        Assertions.assertIterableEquals(
                List.of(saved),
                repository.findLast(userId, 10)
        );
    }

    /**
     * Тестируем сохранение пустой заметки.
     */
    @Test
    void testEmptyNoteStaysEmpty() {
        MoodEntry saved = new MoodEntry(
                LocalDateTime.of(2026, 1, 5, 9, 0),
                5,
                Sphere.REST,
                null
        );

        repository.save(userId, saved);

        Assertions.assertEquals("", repository.findLast(userId, 1).getFirst().note());
    }

    /**
     * Тестируем получение последних записей в обратном хронологическом порядке с учетом лимита.
     */
    @Test
    void testFindLastReturnsNewestFirstAndRespectsLimit() {
        repository.save(userId, testEntry(1, 1));
        repository.save(userId, testEntry(2, 2));
        repository.save(userId, testEntry(3, 3));

        List<MoodEntry> last = repository.findLast(userId, 2);

        Assertions.assertIterableEquals(
                List.of(testEntry(3, 3), testEntry(2, 2)),
                last
        );
    }

    /**
     * Тестируем получение пустого списка при неположительном лимите.
     */
    @Test
    void testFindLastWithNonPositiveLimitIsEmpty() {
        repository.save(userId, testEntry(1, 1));

        Assertions.assertTrue(repository.findLast(userId, 0).isEmpty());
        Assertions.assertTrue(repository.findLast(userId, -1).isEmpty());
    }

    /**
     * Тестируем изолированность записей разных пользователей.
     */
    @Test
    void testEntriesOfDifferentUsersDoNotMix() {
        UUID other = users.getOrCreate(
                new PlatformIdentity(PlatformType.TELEGRAM, "tg-2")
        ).getId();

        repository.save(userId, testEntry(1, 4));
        repository.save(other, testEntry(2, 9));

        Assertions.assertIterableEquals(
                List.of(testEntry(1, 4)),
                repository.findLast(userId, 10)
        );
        Assertions.assertIterableEquals(
                List.of(testEntry(2, 9)),
                repository.findLast(other, 10)
        );
    }

    /**
     * Тестируем включение начала и исключение конца периода при выборке записей.
     */
    @Test
    void testFindByPeriodIncludesStartAndExcludesEnd() {
        repository.save(userId, testEntry(1, 1));
        repository.save(userId, testEntry(2, 2));
        repository.save(userId, testEntry(3, 3));

        List<MoodEntry> result = repository.findByPeriod(
                userId,
                LocalDateTime.of(2026, 1, 1, 12, 0),
                LocalDateTime.of(2026, 1, 3, 12, 0)
        );

        Assertions.assertIterableEquals(
                List.of(testEntry(1, 1), testEntry(2, 2)),
                result
        );
    }

    /**
     * Тестируем отклонение некорректных аргументов периода.
     */
    @Test
    void testFindByPeriodRejectsInvalidArguments() {
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 0, 0);

        IllegalArgumentException periodException = Assertions.assertThrows(
                IllegalArgumentException.class,
                () -> repository.findByPeriod(userId, now, now)
        );
        Assertions.assertEquals(
                "Начало периода должно быть раньше конца",
                periodException.getMessage()
        );

        NullPointerException fromException = Assertions.assertThrows(
                NullPointerException.class,
                () -> repository.findByPeriod(userId, null, now)
        );
        Assertions.assertEquals("from не может null", fromException.getMessage());

        NullPointerException toException = Assertions.assertThrows(
                NullPointerException.class,
                () -> repository.findByPeriod(userId, now, null)
        );
        Assertions.assertEquals("to не может null", toException.getMessage());
    }

    /**
     * Тестируем отклонение сохранения записи для неизвестного пользователя.
     */
    @Test
    void testSaveForUnknownUserFails() {
        UUID unknownUserId = UUID.randomUUID();

        IllegalArgumentException exception = Assertions.assertThrows(
                IllegalArgumentException.class,
                () -> repository.save(unknownUserId, testEntry(1, 5))
        );

        Assertions.assertEquals(
                "Пользователь не найден: " + unknownUserId,
                exception.getMessage()
        );
    }
}