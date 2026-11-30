package ru.urfu.commands;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.urfu.application.BotResponse;
import ru.urfu.repository.inmemory.InMemoryMoodRepository;
import ru.urfu.service.analytics.MoodAnalyticsService;
import ru.urfu.service.fsm.InMemorySessionStore;
import ru.urfu.service.fsm.SessionCoordinator;
import ru.urfu.service.fsm.UserSession;
import ru.urfu.service.fsm.checkin.CheckinFsmHandler;
import ru.urfu.service.fsm.checkin.CheckinKeyboardFactory;
import ru.urfu.service.fsm.stats.StatsFormatter;
import ru.urfu.service.fsm.stats.StatsFsmHandler;
import ru.urfu.service.fsm.stats.StatsKeyboard;
import ru.urfu.service.fsm.verify.VerifyFsmHandler;
import ru.urfu.service.fsm.verify.VerifyKeyboardFactory;
import ru.urfu.service.fsm.verify.VerifySession;
import ru.urfu.service.link.AccountMerger;
import ru.urfu.service.link.InMemoryLinkCodeStore;
import ru.urfu.service.link.LinkService;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Тестирование команды /verify.
 */
class VerifyCommandTest {

    /**
     * Ожидаемое сообщение при вызове команды с параметрами.
     */
    private static final String ARGS_ERROR =
            "❌ Команда /verify вызывается без параметров.";

    /**
     * Ожидаемый первый шаг диалога привязки.
     */
    private static final String CODE_WAIT =
            "Для привязки новой платформы введите код";

    /**
     * Идентификатор тестового пользователя.
     */
    private UUID userId;

    /**
     * Хранилище открытых диалоговых сессий.
     */
    private InMemorySessionStore sessionStore;

    /**
     * Координатор диалоговых сессий.
     */
    private SessionCoordinator sessionCoordinator;

    /**
     * Тестируемая команда.
     */
    private VerifyCommand command;

    /**
     * Создаёт команду с реальным координатором на in-memory зависимостях.
     */
    @BeforeEach
    void setUp() {
        userId = UUID.fromString("00000000-0000-0000-0000-000000000102");
        sessionStore = new InMemorySessionStore();
        InMemoryMoodRepository moodRepository = new InMemoryMoodRepository();
        Clock clock = Clock.fixed(
                Instant.parse("2026-11-02T12:00:00Z"),
                ZoneOffset.UTC
        );
        CheckinFsmHandler checkinFsm = new CheckinFsmHandler(
                moodRepository,
                clock,
                new CheckinKeyboardFactory()
        );
        StatsFsmHandler statsFsm = new StatsFsmHandler(
                moodRepository,
                new MoodAnalyticsService(),
                clock,
                new StatsFormatter(),
                new StatsKeyboard()
        );
        AccountMerger accountMerger = (ownerUserId, joiningUserId) -> true;
        VerifyFsmHandler verifyFsm = new VerifyFsmHandler(
                new LinkService(new InMemoryLinkCodeStore(), accountMerger),
                new VerifyKeyboardFactory()
        );
        sessionCoordinator = new SessionCoordinator(
                sessionStore,
                checkinFsm,
                statsFsm,
                verifyFsm
        );
        command = new VerifyCommand(sessionCoordinator);
    }

    /**
     * Проверяет ключ и описание команды.
     */
    @Test
    void testCommandMetadata() {
        Assertions.assertEquals("/verify", command.getCommandKey());
        Assertions.assertEquals(
                "Подключить текущую платформу по коду",
                command.getDescription()
        );
    }

    /**
     * Проверяет, что команда без аргументов запускает диалог привязки.
     */
    @Test
    void testExecuteWithoutArgsStartsVerifyDialog() {
        BotResponse response = command.execute(userId, new String[0]);

        Assertions.assertEquals(CODE_WAIT, response.text());
        Assertions.assertTrue(response.keyboard().isEmpty());
        Assertions.assertTrue(sessionCoordinator.hasActiveSession(userId));

        UserSession session = sessionStore.findById(userId).orElseThrow();

        Assertions.assertInstanceOf(VerifySession.class, session);
        Assertions.assertEquals(userId, session.userId());
    }

    /**
     * Проверяет, что {@code null} вместо аргументов запускает диалог привязки.
     */
    @Test
    void testExecuteWithNullArgsStartsVerifyDialog() {
        BotResponse response = command.execute(userId, null);

        Assertions.assertEquals(CODE_WAIT, response.text());
        Assertions.assertTrue(sessionCoordinator.hasActiveSession(userId));
    }

    /**
     * Проверяет, что вызов с аргументами возвращает ошибку
     * и не создаёт сессию.
     */
    @Test
    void testExecuteWithArgsReturnsErrorAndDoesNotStartDialog() {
        BotResponse response = command.execute(userId, new String[]{"код"});

        Assertions.assertEquals(ARGS_ERROR, response.text());
        Assertions.assertTrue(response.keyboard().isEmpty());
        Assertions.assertFalse(sessionCoordinator.hasActiveSession(userId));
    }

    /**
     * Проверяет, что конструктор отклоняет {@code null}-координатор.
     */
    @Test
    void testConstructorRejectsNullSessionCoordinator() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> new VerifyCommand(null)
        );

        Assertions.assertEquals(
                "sessionCoordinator не может быть null",
                exception.getMessage()
        );
    }
}
