package ru.urfu.commands;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.urfu.application.BotResponse;
import ru.urfu.repository.InMemoryMoodRepository;
import ru.urfu.service.analytics.MoodAnalyticsService;
import ru.urfu.service.fsm.InMemorySessionStore;
import ru.urfu.service.fsm.SessionCoordinator;
import ru.urfu.service.fsm.checkin.CheckinHandler;
import ru.urfu.service.fsm.checkin.CheckinKeyboardFactory;
import ru.urfu.service.fsm.stats.StatsFormatter;
import ru.urfu.service.fsm.stats.StatsHandler;
import ru.urfu.service.fsm.stats.StatsKeyboard;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

/**
 * Тестирование команды /checkin.
 */
class CheckinCommandTest {

    /**
     * Сообщение о вызове команды с параметрами.
     */
    private final String ARGS_ERROR =
            "❌ Команда /checkin вызывается без параметров.";

    /**
     * Идентификатор пользователя.
     */
    private final UUID userId = UUID.fromString("00000000-0000-0000-0000-000000006767");

    /**
     * Координатор диалоговых сессий.
     */
    private SessionCoordinator sessionCoordinator;

    /**
     * Репозиторий записей настроения.
     */
    private InMemoryMoodRepository moodRepository;

    /**
     * Тестируемая команда.
     */
    private CheckinCommand command;

    /**
     * Создаёт команду с реальным сервисом чекина на in-memory зависимостях.
     */
    @BeforeEach
    void setUp() {
        InMemorySessionStore sessionStore = new InMemorySessionStore();
        moodRepository = new InMemoryMoodRepository();
        Clock clock = Clock.fixed(Instant.parse("2026-11-02T12:00:00Z"), ZoneId.of("Europe/Moscow"));
        CheckinHandler checkinHandler = new CheckinHandler(
                moodRepository,
                clock,
                new CheckinKeyboardFactory(),
                sessionStore
        );
        StatsHandler statsHandler = new StatsHandler(
                moodRepository,
                new MoodAnalyticsService(),
                clock,
                new StatsFormatter(),
                new StatsKeyboard(),
                sessionStore
        );
        sessionCoordinator = new SessionCoordinator(sessionStore, checkinHandler, statsHandler);
        command = new CheckinCommand(sessionCoordinator);
    }

    /**
     * Проверяет, что команда без параметров запускает диалог и не сохраняет запись.
     */
    @Test
    void testExecute_withoutArgs_startsDialog() {
        BotResponse response = command.execute(userId, new String[]{});

        Assertions.assertEquals("Введите оценку от 1 до 10", response.text());
        Assertions.assertTrue(sessionCoordinator.hasActiveSession(userId));
        Assertions.assertTrue(moodRepository.findLast(userId, 10).isEmpty());
    }

    /**
     * Проверяет, что вызов с любыми параметрами возвращает ошибку
     * и не создаёт сессию.
     */
    @Test
    void testExecute_withArgs_returnsArgsError() {
        Assertions.assertEquals(ARGS_ERROR, command.execute(userId, new String[]{"8"}).text());
        Assertions.assertEquals(ARGS_ERROR, command.execute(userId, new String[]{"abc"}).text());
        Assertions.assertEquals(ARGS_ERROR, command.execute(userId, new String[]{"6", "7"}).text());

        Assertions.assertFalse(sessionCoordinator.hasActiveSession(userId));
        Assertions.assertTrue(moodRepository.findLast(userId, 10).isEmpty());
    }

    /**
     * Проверяет ключ и описание команды.
     */
    @Test
    void testCommandMetadata() {
        Assertions.assertEquals("/checkin", command.getCommandKey());
        Assertions.assertEquals("Пошаговая отметка настроения", command.getDescription());
    }
}
