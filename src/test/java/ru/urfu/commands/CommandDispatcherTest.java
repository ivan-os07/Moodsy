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
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

/**
 * Тестируем работу диспетчера команд.
 */
class CommandDispatcherTest {

    /**
     * Идентификатор пользователя, от имени которого вызываются команды.
     */
    private final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000123");

    /**
     * Диспетчер
     */
    private CommandDispatcher dispatcher;

    /**
     * Координатор диалоговых сессий, на который диспетчер передаёт ввод.
     */
    private SessionCoordinator sessionCoordinator;

    /**
     * Фейковая команда
     */
    private FakeCommand fakeCommand;

    /**
     * Инициализация окружения перед каждым тестом.
     * Создаем хранилище с тестовой командой (/test), командами /checkin и /stats,
     * и диспетчер, работающий с этим хранилищем и само хранилище.
     *
     */
    @BeforeEach
    void setup() {
        Clock clock = Clock.fixed(Instant.parse("2026-11-02T12:00:00Z"), ZoneOffset.UTC);
        InMemoryMoodRepository repository = new InMemoryMoodRepository();
        InMemorySessionStore sessionStore = new InMemorySessionStore();
        LinkService linkService = new LinkService(new LinkCodeStore(), (_, _) -> true);
        Map<DialogType, DialogState> entryStates = Map.of(
                DialogType.CHECKIN, new CheckinEntryState(
                        sessionStore,
                        repository,
                        clock,
                        new CheckinKeyboardFactory()
                ),
                DialogType.STATS, new StatsEntryState(
                        sessionStore,
                        repository,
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

        CommandRegistry registry = new CommandRegistry();
        fakeCommand = new FakeCommand("/test", "test description", "answer test");
        registry.register(fakeCommand);
        registry.register(new CheckinCommand(sessionCoordinator));
        registry.register(new StatsCommand(sessionCoordinator));
        dispatcher = new CommandDispatcher(registry, sessionCoordinator);
    }

    /**
     * Тестирование обработки известной(зарегистрированной) команды.
     * Убеждаемся в валидности ответа и за счет FakeCommand
     * проверяем количество вызовов и id пользователя
     */
    @Test
    void testHandle_knownCommand() {
        BotResponse response = dispatcher.handle(USER_ID, "/test");

        Assertions.assertEquals("answer test", response.text());
        Assertions.assertNull(response.keyboard());
        Assertions.assertEquals(USER_ID, fakeCommand.getLastUserId());
        Assertions.assertEquals(1, fakeCommand.getCallCount());
    }

    /**
     * Тестирование обработки неизвестной(незарегистрированной) команды.
     */
    @Test
    void testHandle_unknownCommand() {
        BotResponse response = dispatcher.handle(USER_ID, "/unknown");

        Assertions.assertEquals("Неизвестная команда. Введите /help для справки.", response.text());
        Assertions.assertNull(fakeCommand.getLastUserId());
        Assertions.assertEquals(0, fakeCommand.getCallCount());

    }

    /**
     * Тестирование обработки ошибки при регистрации пустой команды
     */
    @Test
    void testHandle_blankCommand() {
        BotResponse response = dispatcher.handle(USER_ID, "");

        Assertions.assertEquals("Сообщение не может быть пустым!", response.text());
        Assertions.assertNull(fakeCommand.getLastUserId());
        Assertions.assertEquals(0, fakeCommand.getCallCount());

    }

    /**
     * Тестирование обработки команды с несколькими аргументами
     */
    @Test
    void testHandle_commandWithArguments() {
        dispatcher.handle(USER_ID, "/test arg1 arg2 arg3");
        Assertions.assertArrayEquals(new String[]{"arg1", "arg2", "arg3"}, fakeCommand.getLastArgs());
    }

    /**
     * Проверяет, что при открытой сессии обычный текст передаётся в FSM чекина.
     */
    @Test
    void testHandle_textWithActiveSession_routesToCheckinFsm() {
        dispatcher.handle(USER_ID, "/checkin");
        BotResponse response = dispatcher.handle(USER_ID, "7");

        Assertions.assertEquals("Выберете сферу из предложенных:\nДела, Общение, Здоровье, Отдых\n", response.text());
        Assertions.assertTrue(sessionCoordinator.hasActiveSession(USER_ID));
    }

    /**
     * Проверяет, что без открытой сессии обычный текст считается неизвестной командой.
     */
    @Test
    void testHandle_plainTextWithoutSession_returnsUnknownCommand() {
        BotResponse response = dispatcher.handle(USER_ID, "7");

        Assertions.assertEquals("Неизвестная команда. Введите /help для справки.", response.text());
    }

    /**
     * Тестируем, что при открытой сессии (для статистики)
     * обычный текст передается в FSM stats
     */
    @Test
    void testHandle_textWithActiveStatsSession_routesToStatsFsm() {
        dispatcher.handle(USER_ID, "/stats");
        BotResponse response = dispatcher.handle(USER_ID, "week");
        Assertions.assertEquals("Записей нет, используйте /checkin", response.text()
        );
        Assertions.assertNull(response.keyboard());
        Assertions.assertFalse(sessionCoordinator.hasActiveSession(USER_ID));
    }

    /**
     * Тестируем независимость сессий статистики разных пользователей
     */
    @Test
    void testHandle_statsSessionsAreIndependent() {
        UUID anotherUserId = UUID.randomUUID();

        dispatcher.handle(USER_ID, "/stats");
        dispatcher.handle(anotherUserId, "/stats");

        dispatcher.handle(USER_ID, "week");

        Assertions.assertFalse(sessionCoordinator.hasActiveSession(USER_ID));
        Assertions.assertTrue(sessionCoordinator.hasActiveSession(anotherUserId));
    }

    /**
     * Проверяет, что /exit при активной сессии отменяет диалог
     * независимо от регистра и пробелов по краям.
     */
    @Test
    void testHandle_exitWithActiveSession_cancelsSession() {
        dispatcher.handle(USER_ID, "/checkin");

        BotResponse response = dispatcher.handle(USER_ID, "  /EXIT  ");

        Assertions.assertEquals("Диалог отменён.", response.text());
        Assertions.assertNull(response.keyboard());
        Assertions.assertFalse(sessionCoordinator.hasActiveSession(USER_ID));
    }

    /**
     * Проверяет, что /exit без активной сессии считается неизвестной командой.
     */
    @Test
    void testHandle_exitWithoutSession_returnsUnknownCommand() {
        BotResponse response = dispatcher.handle(USER_ID, "/exit");

        Assertions.assertEquals("Неизвестная команда. Введите /help для справки.", response.text());
    }
}