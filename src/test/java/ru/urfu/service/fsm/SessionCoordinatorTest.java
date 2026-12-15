package ru.urfu.service.fsm;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.urfu.application.BotResponse;
import ru.urfu.repository.inmemory.InMemoryMoodRepository;
import ru.urfu.service.analytics.MoodAnalyticsService;
import ru.urfu.service.fsm.checkin.CheckinEntryState;
import ru.urfu.service.fsm.checkin.CheckinKeyboardFactory;
import ru.urfu.service.fsm.checkin.ScoreState;
import ru.urfu.service.fsm.checkin.SphereState;
import ru.urfu.service.fsm.stats.StatsEntryState;
import ru.urfu.service.fsm.stats.StatsFormatter;
import ru.urfu.service.fsm.stats.StatsKeyboard;
import ru.urfu.service.fsm.stats.StatsPeriodState;
import ru.urfu.service.fsm.verify.VerifyCodeState;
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
 * Тестирование координатора диалогов {@link SessionCoordinator}.
 */
class SessionCoordinatorTest {

    /**
     * Хранилище состояний диалогов.
     */
    private InMemorySessionStore sessionStore;

    /**
     * Репозиторий записей настроения.
     */
    private InMemoryMoodRepository moodRepository;

    /**
     * Входные состояния сценариев по типам диалогов.
     */
    private Map<DialogType, DialogState> entryStates;

    /**
     * Тестируемый координатор.
     */
    private SessionCoordinator coordinator;

    /**
     * Идентификатор тестового пользователя.
     */
    private UUID userId;

    /**
     * Создаёт координатор с реальными входными состояниями на in-memory зависимостях.
     */
    @BeforeEach
    void setUp() {
        sessionStore = new InMemorySessionStore();
        moodRepository = new InMemoryMoodRepository();
        Clock clock = Clock.fixed(
                Instant.parse("2026-11-02T12:00:00Z"),
                ZoneOffset.UTC
        );
        LinkService linkService = new LinkService(new LinkCodeStore(), (_, _) -> true);
        entryStates = Map.of(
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
        coordinator = new SessionCoordinator(sessionStore, entryStates);
        userId = UUID.randomUUID();
    }

    /**
     * Проверяет, что старт чекина сохраняет состояние ожидания оценки.
     */
    @Test
    void testStartCheckinStoresScoreState() {
        BotResponse response = coordinator.start(userId, DialogType.CHECKIN);

        Assertions.assertEquals("Введите оценку от 1 до 10", response.text());
        Assertions.assertNotNull(response.keyboard());
        Assertions.assertTrue(coordinator.hasActiveSession(userId));

        DialogState state = sessionStore.findById(userId).orElseThrow();
        Assertions.assertInstanceOf(ScoreState.class, state);
    }

    /**
     * Проверяет, что старт статистики сохраняет состояние выбора периода.
     */
    @Test
    void testStartStatsStoresStatsPeriodState() {
        BotResponse response = coordinator.start(userId, DialogType.STATS);

        Assertions.assertEquals("Выберите период статистики:", response.text());
        Assertions.assertNotNull(response.keyboard());
        Assertions.assertTrue(coordinator.hasActiveSession(userId));

        DialogState state = sessionStore.findById(userId).orElseThrow();
        Assertions.assertInstanceOf(StatsPeriodState.class, state);
    }

    /**
     * Проверяет, что старт привязки сохраняет состояние ввода кода.
     */
    @Test
    void testStartVerifyStoresVerifyCodeState() {
        BotResponse response = coordinator.start(userId, DialogType.VERIFY);

        Assertions.assertEquals(
                "Для привязки новой платформы введите код",
                response.text()
        );
        Assertions.assertNull(response.keyboard());
        Assertions.assertTrue(coordinator.hasActiveSession(userId));

        DialogState state = sessionStore.findById(userId).orElseThrow();
        Assertions.assertInstanceOf(VerifyCodeState.class, state);
    }

    /**
     * Проверяет, что ввод в сценарии привязки передаётся состоянию {@link VerifyCodeState}.
     */
    @Test
    void testHandleVerifyInputRoutesToVerifyState() {
        coordinator.start(userId, DialogType.VERIFY);

        BotResponse response = coordinator.handle(userId, "не-код");

        Assertions.assertEquals("Ошибка неверный код", response.text());
        Assertions.assertNotNull(response.keyboard());
        Assertions.assertTrue(coordinator.hasActiveSession(userId));
    }

    /**
     * Проверяет, что повторный старт перезаписывает предыдущее состояние другим диалогом.
     */
    @Test
    void testStartReplacesExistingSession() {
        coordinator.start(userId, DialogType.CHECKIN);

        coordinator.start(userId, DialogType.STATS);

        DialogState state = sessionStore.findById(userId).orElseThrow();

        Assertions.assertInstanceOf(StatsPeriodState.class, state);
        Assertions.assertTrue(coordinator.hasActiveSession(userId));
    }

    /**
     * Проверяет, что ввод без открытой сессии возвращает подсказку.
     */
    @Test
    void testHandleWithoutActiveSessionReturnsNoSession() {
        BotResponse response = coordinator.handle(userId, "7");

        Assertions.assertEquals("Активного диалога нет.", response.text());
        Assertions.assertFalse(coordinator.hasActiveSession(userId));
    }

    /**
     * Проверяет, что ввод оценки в диалоге чекина переводит состояние в {@link SphereState}.
     */
    @Test
    void testHandleCheckinInputUpdatesState() {
        coordinator.start(userId, DialogType.CHECKIN);

        BotResponse response = coordinator.handle(userId, "7");

        Assertions.assertEquals("""
                Выберете сферу из предложенных:
                Дела, Общение, Здоровье, Отдых
                """, response.text()
        );

        DialogState state = sessionStore.findById(userId).orElseThrow();

        Assertions.assertInstanceOf(SphereState.class, state);
    }

    /**
     * Проверяет, что ввод периода статистики завершает диалог и удаляет состояние.
     */
    @Test
    void testHandleStatsInputFinishesSession() {
        coordinator.start(userId, DialogType.STATS);

        BotResponse response = coordinator.handle(userId, "week");

        Assertions.assertEquals("Записей нет, используйте /checkin", response.text());
        Assertions.assertFalse(coordinator.hasActiveSession(userId));
        Assertions.assertTrue(sessionStore.findById(userId).isEmpty());
    }

    /**
     * Проверяет, что отмена чекина удаляет состояние и не сохраняет запись.
     */
    @Test
    void testHandleCheckinRejectFinishesSession() {
        coordinator.start(userId, DialogType.CHECKIN);
        coordinator.handle(userId, "7");
        coordinator.handle(userId, "Дела");
        coordinator.handle(userId, "заметка");

        BotResponse response = coordinator.handle(userId, "/reject");

        Assertions.assertEquals("Сессия завершена без сохранения отметки",
                response.text()
        );
        Assertions.assertFalse(coordinator.hasActiveSession(userId));
        Assertions.assertTrue(moodRepository.findLast(userId, 10).isEmpty());
    }

    /**
     * Проверяет, что диалоги разных пользователей не влияют друг на друга.
     */
    @Test
    void testSessionsOfDifferentUsersAreIndependent() {
        UUID anotherUserId = UUID.randomUUID();

        coordinator.start(userId, DialogType.CHECKIN);
        coordinator.start(anotherUserId, DialogType.STATS);

        coordinator.handle(userId, "7");

        DialogState firstState = sessionStore.findById(userId).orElseThrow();
        DialogState secondState = sessionStore.findById(anotherUserId).orElseThrow();

        Assertions.assertInstanceOf(SphereState.class, firstState);
        Assertions.assertInstanceOf(StatsPeriodState.class, secondState);

        coordinator.handle(anotherUserId, "week");

        Assertions.assertFalse(coordinator.hasActiveSession(anotherUserId));
        Assertions.assertTrue(coordinator.hasActiveSession(userId));
    }

    /**
     * Проверяет, что cancel удаляет открытую сессию.
     */
    @Test
    void testCancelRemovesSession() {
        coordinator.start(userId, DialogType.CHECKIN);

        coordinator.cancel(userId);

        Assertions.assertFalse(coordinator.hasActiveSession(userId));
        Assertions.assertTrue(sessionStore.findById(userId).isEmpty());
    }

    /**
     * Проверяет, что cancel без открытой сессии не выбрасывает исключение.
     */
    @Test
    void testCancelWithoutSessionDoesNothing() {
        coordinator.cancel(userId);

        Assertions.assertFalse(coordinator.hasActiveSession(userId));
    }

    /**
     * Проверяет, что hasActiveSession отражает состояние хранилища.
     */
    @Test
    void testHasActiveSessionReflectsStore() {
        Assertions.assertFalse(coordinator.hasActiveSession(userId));

        sessionStore.save(userId, (_, _) -> new BotResponse("ok"));

        Assertions.assertTrue(coordinator.hasActiveSession(userId));

        sessionStore.remove(userId);

        Assertions.assertFalse(coordinator.hasActiveSession(userId));
    }

    /**
     * Проверяет, что запуск незарегистрированного типа диалога приводит к исключению.
     */
    @Test
    void testStartUnregisteredDialogTypeThrows() {
        SessionCoordinator emptyCoordinator = new SessionCoordinator(sessionStore, Map.of());

        IllegalStateException exception = Assertions.assertThrows(
                IllegalStateException.class,
                () -> emptyCoordinator.start(userId, DialogType.CHECKIN)
        );

        Assertions.assertEquals(
                "Не зарегистрировано входное состояние для диалога: CHECKIN",
                exception.getMessage()
        );
    }

    /**
     * Проверяет, что конструктор отклоняет {@code null}-хранилище состояний.
     */
    @Test
    void testConstructorRejectsNullSessionStore() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> new SessionCoordinator(null, entryStates)
        );

        Assertions.assertEquals("sessionStore не может быть null", exception.getMessage());
    }

    /**
     * Проверяет, что конструктор отклоняет {@code null}-карту входных состояний.
     */
    @Test
    void testConstructorRejectsNullEntryStates() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> new SessionCoordinator(sessionStore, null)
        );

        Assertions.assertEquals("entryStates не может быть null", exception.getMessage());
    }

    /**
     * Проверяет, что старт с {@code null}-идентификатором пользователя
     * вызывает {@link NullPointerException}.
     */
    @Test
    void testStartRejectsNullUserId() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> coordinator.start(null, DialogType.CHECKIN)
        );

        Assertions.assertEquals("userId не может быть null", exception.getMessage());
    }

    /**
     * Проверяет, что старт с {@code null}-типом диалога
     * вызывает {@link NullPointerException}.
     */
    @Test
    void testStartRejectsNullDialogType() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> coordinator.start(userId, null)
        );

        Assertions.assertEquals("dialogType не может быть null", exception.getMessage());
    }

    /**
     * Проверяет, что обработка ввода с {@code null}-идентификатором пользователя
     * вызывает {@link NullPointerException}.
     */
    @Test
    void testHandleRejectsNullUserId() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> coordinator.handle(null, "7")
        );

        Assertions.assertEquals("userId не может быть null", exception.getMessage());
    }

    /**
     * Проверяет, что проверка сессии с {@code null}-идентификатором пользователя
     * вызывает {@link NullPointerException}.
     */
    @Test
    void testHasActiveSessionRejectsNullUserId() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> coordinator.hasActiveSession(null)
        );

        Assertions.assertEquals("userId не может быть null", exception.getMessage());
    }

    /**
     * Проверяет, что отмена с {@code null}-идентификатором пользователя
     * вызывает {@link NullPointerException}.
     */
    @Test
    void testCancelRejectsNullUserId() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> coordinator.cancel(null)
        );

        Assertions.assertEquals("userId не может быть null", exception.getMessage());
    }
}
