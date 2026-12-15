package ru.urfu.commands;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.urfu.application.BotResponse;
import ru.urfu.repository.inmemory.InMemoryMoodRepository;
import ru.urfu.service.analytics.MoodAnalyticsService;
import ru.urfu.service.fsm.DialogState;
import ru.urfu.service.fsm.DialogType;
import ru.urfu.service.fsm.InMemorySessionStore;
import ru.urfu.service.fsm.SessionCoordinator;
import ru.urfu.service.fsm.checkin.CheckinEntryState;
import ru.urfu.service.fsm.checkin.CheckinKeyboardFactory;
import ru.urfu.service.fsm.stats.StatsEntryState;
import ru.urfu.service.fsm.stats.StatsFormatter;
import ru.urfu.service.fsm.stats.StatsKeyboard;
import ru.urfu.service.fsm.verify.VerifyEntryState;
import ru.urfu.service.fsm.verify.VerifyKeyboardFactory;
import ru.urfu.service.link.LinkCodeStore;
import ru.urfu.service.link.LinkService;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

/**
 * Проверяет формирование статистики по команде /stats
 * на фиксированном времени
 */
public class StatsCommandTest {

    /**
     * Тестируемая команда.
     */
    private StatsCommand command;

    /**
     * Координатор диалоговых сессий.
     */
    private SessionCoordinator sessionCoordinator;

    /**
     * Идентификатор тестового пользователя.
     */
    private UUID userId;

    /**
     * Создаёт команду /stats с реальным координатором на in-memory зависимостях.
     */
    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        Clock clock = Clock.fixed(
                Instant.parse("2026-11-02T12:00:00Z"),
                ZoneId.of("Europe/Moscow")
        );
        InMemoryMoodRepository moodRepository = new InMemoryMoodRepository();
        InMemorySessionStore sessionStore = new InMemorySessionStore();
        LinkService linkService = new LinkService(new LinkCodeStore(), (_, _) -> true);
        Map<DialogType, DialogState> entryStates = Map.of(
                DialogType.CHECKIN, new CheckinEntryState(
                        sessionStore,
                        moodRepository,
                        clock,
                        new CheckinKeyboardFactory()
                ),
                DialogType.STATS, new StatsEntryState(
                        sessionStore,
                        moodRepository,
                        new MoodAnalyticsService(),
                        clock,
                        new StatsFormatter(),
                        new StatsKeyboard()
                ),
                DialogType.VERIFY, new VerifyEntryState(
                        sessionStore,
                        linkService,
                        new VerifyKeyboardFactory()
                )
        );
        sessionCoordinator = new SessionCoordinator(sessionStore, entryStates);
        command = new StatsCommand(sessionCoordinator);
    }

    /**
     * Проверяет ключ команды.
     */
    @Test
    void testGetCommandKey() {
        Assertions.assertEquals("/stats", command.getCommandKey());
    }

    /**
     * Проверяет описание команды.
     */
    @Test
    void testGetDescription() {
        Assertions.assertEquals(
                "Получить статистику своих отметок",
                command.getDescription()
        );
    }

    /**
     * Проверяет, что команда без аргументов запускает диалог статистики.
     */
    @Test
    void testExecuteStartsSession() {
        BotResponse result = command.execute(userId, new String[0]);

        Assertions.assertEquals(
                "Выберите период статистики:",
                result.text()
        );
        Assertions.assertTrue(sessionCoordinator.hasActiveSession(userId));
    }

    /**
     * Проверяет, что {@code null} вместо аргументов запускает диалог статистики.
     */
    @Test
    void testExecuteWithNullArguments() {
        BotResponse result = command.execute(userId, null);

        Assertions.assertEquals(
                "Выберите период статистики:",
                result.text()
        );
        Assertions.assertTrue(sessionCoordinator.hasActiveSession(userId));
    }

    /**
     * Проверяет, что вызов с аргументами возвращает ошибку и не создаёт сессию.
     */
    @Test
    void testExecuteRejectArguments() {
        String expected = "❌ Команда /stats вызывается без параметров";

        Assertions.assertEquals(
                expected,
                command.execute(userId, new String[]{"week"}).text()
        );
        Assertions.assertEquals(
                expected,
                command.execute(userId, new String[]{"month"}).text()
        );
        Assertions.assertFalse(sessionCoordinator.hasActiveSession(userId));
    }

    /**
     * Проверяет, что запуск диалога возвращает клавиатуру выбора периода.
     */
    @Test
    void testExecuteWithResponseStartsSession() {
        BotResponse response = command.execute(userId, new String[0]);

        Assertions.assertEquals(
                "Выберите период статистики:",
                response.text()
        );
        Assertions.assertNotNull(response.keyboard());
        Assertions.assertTrue(sessionCoordinator.hasActiveSession(userId));
    }

    /**
     * Проверяет, что вызов с аргументом возвращает ошибку без клавиатуры
     * и не создаёт сессию.
     */
    @Test
    void testExecuteWithResponseRejectArguments() {
        BotResponse response = command.execute(userId, new String[]{"month"});

        Assertions.assertEquals(
                "❌ Команда /stats вызывается без параметров",
                response.text()
        );
        Assertions.assertNull(response.keyboard());
        Assertions.assertFalse(sessionCoordinator.hasActiveSession(userId));
    }

    /**
     * Проверяет, что вызов с несколькими аргументами возвращает ошибку
     * и не создаёт сессию.
     */
    @Test
    void testExecuteWithResponseRejectMultiplyArguments() {
        BotResponse response = command.execute(userId, new String[]{"week", "month"});

        Assertions.assertEquals(
                "❌ Команда /stats вызывается без параметров",
                response.text()
        );
        Assertions.assertFalse(sessionCoordinator.hasActiveSession(userId));
    }

    /**
     * Проверяет, что повторный запуск команды оставляет диалог активным.
     */
    @Test
    void testRepeatedExecute() {
        command.execute(userId, new String[0]);
        command.execute(userId, new String[0]);

        Assertions.assertTrue(sessionCoordinator.hasActiveSession(userId));
    }
}
