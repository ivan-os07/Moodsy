package ru.urfu.service.fsm.stats;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import ru.urfu.application.BotResponse;
import ru.urfu.application.Keyboard;
import ru.urfu.model.MoodEntry;
import ru.urfu.model.Sphere;
import ru.urfu.repository.InMemoryMoodRepository;
import ru.urfu.service.analytics.MoodAnalyticsService;
import ru.urfu.service.fsm.InMemorySessionStore;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Тестируем обработчик диалога получения статистики
 */
class StatsHandlerTest {

    /**
     * Сервис конечного автомата статистики
     */
    private StatsHandler service;

    /**
     * Репозиторий отметок
     */
    private InMemoryMoodRepository repository;

    /**
     * Внутренний идентификатор пользователя
     */
    private UUID userId;

    /**
     * Хранилище открытых сессий
     */
    private InMemorySessionStore sessionStore;

    /**
     * Создаёт сервис статистики на in-memory репозитории и фиксированном времени
     */
    @BeforeEach
    void setUp() {
        repository = new InMemoryMoodRepository();
        sessionStore = new InMemorySessionStore();
        userId = UUID.randomUUID();

        Clock clock = Clock.fixed(
                Instant.parse("2026-11-04T12:00:00Z"),
                ZoneOffset.ofHours(3)
        );

        service = new StatsHandler(
                repository,
                new MoodAnalyticsService(),
                clock,
                new StatsFormatter(),
                new StatsKeyboard(),
                sessionStore
        );
    }

    /**
     * Тестируем запуск диалога, создание сессии и наличие клавиатуры выбора периода
     */
    @Test
    void testStartCreatesSessionAndShowsPeriods() {
        BotResponse result = service.start(userId);

        Assertions.assertEquals("Выберите период статистики:", result.text());

        StatsSession session = currentSession();
        Assertions.assertEquals(userId, session.userId());

        Keyboard keyboard = result.keyboard().orElseThrow();

        Assertions.assertEquals(2, keyboard.rows().size());

        Assertions.assertEquals(2, keyboard.rows().getFirst().buttons().size());
        Assertions.assertEquals("Неделя", keyboard.rows().getFirst().buttons().getFirst().label());
        Assertions.assertEquals("week", keyboard.rows().getFirst().buttons().getFirst().action());

        Assertions.assertEquals("Месяц", keyboard.rows().get(0).buttons().get(1).label());
        Assertions.assertEquals("month", keyboard.rows().get(0).buttons().get(1).action());

        Assertions.assertEquals("Отмена", keyboard.rows().get(1).buttons().getFirst().label());
        Assertions.assertEquals("/exit", keyboard.rows().get(1).buttons().getFirst().action());
    }

    /**
     * Тестируем, что неизвестный период не завершает диалог и возвращает клавиатуру
     */
    @Test
    void testInvalidPeriodDoesNotFinishSession() {
        startDialog();
        BotResponse result = send("year");

        Assertions.assertEquals(
                "❌ Ошибка: необходимо выбрать один из предложенных периодов",
                result.text()
        );
        Assertions.assertTrue(result.keyboard().isPresent());
        Assertions.assertTrue(sessionStore.hasSession(userId));
    }

    /**
     * Тестируем расчёт недельной статистики только по записям выбранной недели
     */
    @Test
    void testSelectWeekReturnsStatisticsForCurrentWeek() {
        repository.save(userId, entry("2026-11-02T10:00", 5, Sphere.WORK));
        repository.save(userId, entry("2026-11-03T10:00", 9, Sphere.WORK));
        repository.save(userId, entry("2026-11-08T23:59", 7, Sphere.SOCIAL));
        repository.save(userId, entry("2026-11-09T00:00", 1, Sphere.REST));

        startDialog();
        BotResponse result = send("week");

        Assertions.assertEquals("""
                📊 Статистика за неделю (02.11.2026 - 08.11.2026)
                Средняя оценка: 7,00/10
                Лучший день: 03.11.2026 10:00 - 9/10
                Худший день: 02.11.2026 10:00 - 5/10
                Самая частая сфера: Дела (2 отметки)""", result.text()
        );
        Assertions.assertTrue(result.keyboard().isEmpty());
        Assertions.assertFalse(sessionStore.hasSession(userId));
    }

    /**
     * Тестируем расчёт месячной статистики с календарными границами месяца.
     */
    @Test
    void testSelectMonthReturnsStatisticsForCurrentMonth() {
        repository.save(userId, entry("2026-10-31T23:59", 1, Sphere.REST));
        repository.save(userId, entry("2026-11-01T10:00", 4, Sphere.WORK));
        repository.save(userId, entry("2026-11-30T10:00", 10, Sphere.WORK));
        repository.save(userId, entry("2026-12-01T00:00", 1, Sphere.SOCIAL));

        startDialog();
        BotResponse result = send("month");

        Assertions.assertEquals("""
                📊 Статистика за месяц (01.11.2026 - 30.11.2026)
                Средняя оценка: 7,00/10
                Лучший день: 30.11.2026 10:00 - 10/10
                Худший день: 01.11.2026 10:00 - 4/10
                Самая частая сфера: Дела (2 отметки)""", result.text()
        );
        Assertions.assertTrue(result.keyboard().isEmpty());
        Assertions.assertFalse(sessionStore.hasSession(userId));
    }

    /**
     * Тестируем правильное склонение слова "отметка" для разных количеств записей
     *
     * @param count        количество отметок
     * @param expectedWord ожидаемая форма слова
     */
    @ParameterizedTest
    @CsvSource({
            "1, отметка",
            "2, отметки",
            "4, отметки",
            "5, отметок",
            "11, отметок",
            "21, отметка"
    })
    void testStatisticsUsesCorrectMarkWord(int count, String expectedWord) {
        for (int i = 0; i < count; i++) {
            repository.save(
                    userId,
                    entry(
                            LocalDateTime.of(2026, 11, 2, 10, 0)
                                    .plusMinutes(i)
                                    .toString(),
                            5,
                            Sphere.WORK
                    )
            );
        }

        startDialog();
        BotResponse result = send("week");

        Assertions.assertEquals(
                """
                        📊 Статистика за неделю (02.11.2026 - 08.11.2026)
                        Средняя оценка: 5,00/10
                        Лучший день: 02.11.2026 10:00 - 5/10
                        Худший день: 02.11.2026 10:00 - 5/10
                        Самая частая сфера: Дела (%d %s)""".formatted(count, expectedWord), result.text()

        );
    }

    /**
     * Тестируем сообщение при отсутствии отметок за выбранный период
     */
    @Test
    void testSelectPeriodWithoutEntriesReturnsEmptyMessage() {
        startDialog();
        BotResponse result = send("week");

        Assertions.assertEquals("Записей нет, используйте /checkin",
                result.text());
        Assertions.assertTrue(result.keyboard().isEmpty());
        Assertions.assertFalse(sessionStore.hasSession(userId));
    }

    /**
     * Тестируем, что пробелы и регистр не мешают распознаванию периода
     */
    @Test
    void testSelectPeriodTrimsInputAndIgnoresCase() {
        repository.save(userId, entry("2026-11-02T10:00", 6, Sphere.HEALTH));

        startDialog();
        BotResponse result = send("  WEEK  ");

        Assertions.assertEquals("""
                📊 Статистика за неделю (02.11.2026 - 08.11.2026)
                Средняя оценка: 6,00/10
                Лучший день: 02.11.2026 10:00 - 6/10
                Худший день: 02.11.2026 10:00 - 6/10
                Самая частая сфера: Здоровье (1 отметка)""", result.text()
        );
        Assertions.assertTrue(result.keyboard().isEmpty());
        Assertions.assertFalse(sessionStore.hasSession(userId));
    }

    /**
     * Тестируем, что null вместо пользовательского ввода обрабатывается
     * как неизвестный период и не завершает диалог
     */
    @Test
    void testNullInputDoesNotFinishSession() {
        startDialog();
        BotResponse result = send(null);

        Assertions.assertEquals(
                "❌ Ошибка: необходимо выбрать один из предложенных периодов",
                result.text()
        );
        Assertions.assertTrue(result.keyboard().isPresent());
        Assertions.assertTrue(sessionStore.hasSession(userId));
    }

    /**
     * Тестируем, что статистика строится по пользователю из переданной сессии
     */
    @Test
    void testHandleUsesUserFromSession() {
        UUID anotherUserId = UUID.randomUUID();
        repository.save(userId, entry("2026-11-02T10:00", 6, Sphere.HEALTH));

        BotResponse anotherUserResult = service.handle(new StatsSession(anotherUserId), "week");
        BotResponse firstUserResult = service.handle(new StatsSession(userId), "week");

        Assertions.assertEquals(
                "Записей нет, используйте /checkin",
                anotherUserResult.text()
        );
        Assertions.assertEquals("""
                📊 Статистика за неделю (02.11.2026 - 08.11.2026)
                Средняя оценка: 6,00/10
                Лучший день: 02.11.2026 10:00 - 6/10
                Худший день: 02.11.2026 10:00 - 6/10
                Самая частая сфера: Здоровье (1 отметка)""", firstUserResult.text()
        );
    }

    /**
     * Обработка сообщения с {@code null}-сессией вызывает {@link NullPointerException}
     */
    @Test
    void testHandleRejectsNullSession() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> service.handle(null, "week")
        );

        Assertions.assertEquals("session не может быть null", exception.getMessage());
    }

    /**
     * Запускает новый диалог статистики, сохраняя начальную сессию в хранилище
     */
    private void startDialog() {
        service.start(userId);
    }

    /**
     * Передаёт ввод в текущую сессию из хранилища
     *
     * @param input текст сообщения или значение нажатой кнопки
     * @return ответ бота на текущий шаг
     */
    private BotResponse send(String input) {
        StatsSession session = currentSession();
        return service.handle(session, input);
    }

    /**
     * Возвращает текущую сессию статистики из хранилища
     *
     * @return текущая сессия статистики
     * @throws AssertionError если активная сессия не найдена
     */
    private StatsSession currentSession() {
        return (StatsSession) sessionStore.findById(userId)
                .orElseThrow(() -> new AssertionError("Ожидалась активная сессия статистики"));
    }

    /**
     * Создаёт отметку для тестовых сценариев статистики
     *
     * @param dateTime дата и время отметки
     * @param score    оценка настроения
     * @param sphere   сфера отметки
     * @return созданная отметка
     */
    private MoodEntry entry(String dateTime, int score, Sphere sphere) {
        return new MoodEntry(LocalDateTime.parse(dateTime), score, sphere, "");
    }
}
