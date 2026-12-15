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
import ru.urfu.repository.inmemory.InMemoryMoodRepository;
import ru.urfu.service.analytics.MoodAnalyticsService;
import ru.urfu.service.fsm.DialogState;
import ru.urfu.service.fsm.InMemorySessionStore;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Тестирование состояний диалога команды {@code /stats}:
 * {@link StatsEntryState} и {@link StatsPeriodState}.
 */
class StatsStatesTest {

    /**
     * Хранилище состояний диалогов.
     */
    private InMemorySessionStore sessionStore;

    /**
     * Репозиторий отметок настроения.
     */
    private InMemoryMoodRepository repository;

    /**
     * Фиксированный источник времени.
     */
    private Clock clock;

    /**
     * Сервис аналитики настроения.
     */
    private MoodAnalyticsService analyticsService;

    /**
     * Форматтер статистики.
     */
    private StatsFormatter statsFormatter;

    /**
     * Фабрика клавиатуры выбора периода.
     */
    private StatsKeyboard statsKeyboard;

    /**
     * Входное состояние сценария статистики.
     */
    private StatsEntryState entryState;

    /**
     * Идентификатор тестового пользователя.
     */
    private UUID userId;

    /**
     * Инициализирует хранилища, фиксированное время и состояния статистики.
     */
    @BeforeEach
    void setUp() {
        sessionStore = new InMemorySessionStore();
        repository = new InMemoryMoodRepository();
        userId = UUID.randomUUID();

        // 2026-11-04 (среда), 15:00 по Москве
        clock = Clock.fixed(
                Instant.parse("2026-11-04T12:00:00Z"),
                ZoneOffset.ofHours(3)
        );
        analyticsService = new MoodAnalyticsService();
        statsFormatter = new StatsFormatter();
        statsKeyboard = new StatsKeyboard();
        entryState = new StatsEntryState(
                sessionStore, repository, analyticsService, clock, statsFormatter, statsKeyboard
        );
    }

    /**
     * Проверяет запуск диалога, сохранение {@link StatsPeriodState} и клавиатуру выбора периода.
     */
    @Test
    void testStartCreatesStatsPeriodStateAndShowsPeriods() {
        BotResponse response = startDialog();

        Assertions.assertEquals("Выберите период статистики:", response.text());
        Assertions.assertInstanceOf(StatsPeriodState.class, currentState());

        Keyboard keyboard = response.keyboard();
        Assertions.assertNotNull(keyboard);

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
     * Проверяет, что неизвестный период не завершает диалог и возвращает клавиатуру.
     */
    @Test
    void testInvalidPeriodDoesNotFinishSession() {
        startDialog();
        DialogState before = currentState();

        BotResponse response = send("year");

        Assertions.assertEquals(
                "❌ Ошибка: необходимо выбрать один из предложенных периодов",
                response.text()
        );
        Assertions.assertNotNull(response.keyboard());
        Assertions.assertSame(before, currentState());
    }

    /**
     * Проверяет расчёт недельной статистики только по записям выбранной недели.
     */
    @Test
    void testSelectWeekReturnsStatisticsForCurrentWeek() {
        repository.save(userId, entry("2026-11-02T10:00", 5, Sphere.WORK));
        repository.save(userId, entry("2026-11-03T10:00", 9, Sphere.WORK));
        repository.save(userId, entry("2026-11-08T23:59", 7, Sphere.SOCIAL));
        repository.save(userId, entry("2026-11-09T00:00", 1, Sphere.REST));

        startDialog();
        BotResponse response = send("week");

        Assertions.assertEquals("""
                📊 Статистика за неделю (02.11.2026 - 08.11.2026)
                Средняя оценка: 7,00/10
                Лучший день: 03.11.2026 10:00 - 9/10
                Худший день: 02.11.2026 10:00 - 5/10
                Самая частая сфера: Дела (2 отметки)""", response.text()
        );
        Assertions.assertNull(response.keyboard());
        Assertions.assertFalse(sessionStore.hasSession(userId));
    }

    /**
     * Проверяет расчёт месячной статистики с календарными границами месяца.
     */
    @Test
    void testSelectMonthReturnsStatisticsForCurrentMonth() {
        repository.save(userId, entry("2026-10-31T23:59", 1, Sphere.REST));
        repository.save(userId, entry("2026-11-01T10:00", 4, Sphere.WORK));
        repository.save(userId, entry("2026-11-30T10:00", 10, Sphere.WORK));
        repository.save(userId, entry("2026-12-01T00:00", 1, Sphere.SOCIAL));

        startDialog();
        BotResponse response = send("month");

        Assertions.assertEquals("""
                📊 Статистика за месяц (01.11.2026 - 30.11.2026)
                Средняя оценка: 7,00/10
                Лучший день: 30.11.2026 10:00 - 10/10
                Худший день: 01.11.2026 10:00 - 4/10
                Самая частая сфера: Дела (2 отметки)""", response.text()
        );
        Assertions.assertNull(response.keyboard());
        Assertions.assertFalse(sessionStore.hasSession(userId));
    }

    /**
     * Проверяет правильное склонение слова "отметка" для разных количеств записей.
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
        BotResponse response = send("week");

        Assertions.assertTrue(
                response.text().endsWith("(" + count + " " + expectedWord + ")")
        );
    }

    /**
     * Проверяет сообщение при отсутствии отметок за выбранный период.
     */
    @Test
    void testSelectPeriodWithoutEntriesReturnsEmptyMessage() {
        startDialog();
        BotResponse response = send("week");

        Assertions.assertEquals("Записей нет, используйте /checkin", response.text());
        Assertions.assertNull(response.keyboard());
        Assertions.assertFalse(sessionStore.hasSession(userId));
    }

    /**
     * Проверяет, что пробелы и регистр не мешают распознаванию периода.
     */
    @Test
    void testSelectPeriodTrimsInputAndIgnoresCase() {
        repository.save(userId, entry("2026-11-02T10:00", 6, Sphere.HEALTH));

        startDialog();
        BotResponse response = send("  WEEK  ");

        Assertions.assertEquals("""
                📊 Статистика за неделю (02.11.2026 - 08.11.2026)
                Средняя оценка: 6,00/10
                Лучший день: 02.11.2026 10:00 - 6/10
                Худший день: 02.11.2026 10:00 - 6/10
                Самая частая сфера: Здоровье (1 отметка)""", response.text()
        );
        Assertions.assertNull(response.keyboard());
        Assertions.assertFalse(sessionStore.hasSession(userId));
    }

    /**
     * Проверяет, что пустой ввод не завершает диалог и оставляет пользователя в {@link StatsPeriodState}.
     */
    @Test
    void testEmptyInputDoesNotFinishSession() {
        startDialog();
        BotResponse response = send("");

        Assertions.assertEquals(
                "❌ Ошибка: необходимо выбрать один из предложенных периодов",
                response.text()
        );
        Assertions.assertNotNull(response.keyboard());
        Assertions.assertInstanceOf(StatsPeriodState.class, currentState());
    }

    /**
     * Проверяет, что статистика строится по идентификатору пользователя из {@code handle}.
     */
    @Test
    void testHandleUsesPassedUserId() {
        UUID anotherUserId = UUID.randomUUID();
        repository.save(userId, entry("2026-11-02T10:00", 6, Sphere.HEALTH));

        StatsPeriodState periodState = new StatsPeriodState(
                sessionStore, repository, analyticsService, clock, statsFormatter, statsKeyboard
        );

        BotResponse anotherUserResponse = periodState.handle(anotherUserId, "week");
        BotResponse firstUserResponse = periodState.handle(userId, "week");

        Assertions.assertEquals("Записей нет, используйте /checkin", anotherUserResponse.text());
        Assertions.assertTrue(firstUserResponse.text().contains("Статистика за неделю"));
    }

    /**
     * Проверяет отклонение {@code null}-аргументов в {@code handle}.
     */
    @Test
    void testHandleRejectsNullArguments() {
        startDialog();

        Assertions.assertEquals(
                "userId не может быть null",
                Assertions.assertThrows(
                        NullPointerException.class,
                        () -> entryState.handle(null, "")
                ).getMessage()
        );
        Assertions.assertEquals(
                "input не может быть null",
                Assertions.assertThrows(
                        NullPointerException.class,
                        () -> currentState().handle(userId, null)
                ).getMessage()
        );
    }

    /**
     * Запускает диалог статистики через {@link StatsEntryState}.
     *
     * @return первый ответ диалога
     */
    private BotResponse startDialog() {
        return entryState.handle(userId, "");
    }

    /**
     * Передаёт ввод текущему состоянию из хранилища.
     *
     * @param input текст сообщения или значение нажатой кнопки
     * @return ответ текущего состояния
     */
    private BotResponse send(String input) {
        return currentState().handle(userId, input);
    }

    /**
     * Возвращает текущее состояние пользователя из хранилища.
     *
     * @return текущее состояние
     */
    private DialogState currentState() {
        return sessionStore.findById(userId)
                .orElseThrow(() -> new AssertionError("Ожидалось активное состояние статистики"));
    }

    /**
     * Создаёт отметку для тестовых сценариев статистики.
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
