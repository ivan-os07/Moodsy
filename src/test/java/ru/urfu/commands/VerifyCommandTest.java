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
import ru.urfu.service.fsm.verify.VerifyCodeState;
import ru.urfu.service.fsm.verify.VerifyEntryState;
import ru.urfu.service.fsm.verify.VerifyKeyboardFactory;
import ru.urfu.service.link.AccountMerger;
import ru.urfu.service.link.LinkCodeStore;
import ru.urfu.service.link.LinkService;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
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
        AccountMerger accountMerger = (_, _) -> true;
        LinkService linkService = new LinkService(new LinkCodeStore(), accountMerger);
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
        Assertions.assertNull(response.keyboard());
        Assertions.assertTrue(sessionCoordinator.hasActiveSession(userId));

        DialogState state = sessionStore.findById(userId).orElseThrow();

        Assertions.assertInstanceOf(VerifyCodeState.class, state);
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
        Assertions.assertNull(response.keyboard());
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
