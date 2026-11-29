package ru.urfu.service.fsm;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.urfu.application.BotResponse;
import ru.urfu.repository.InMemoryMoodRepository;
import ru.urfu.service.analytics.MoodAnalyticsService;
import ru.urfu.service.fsm.checkin.CheckinFsmService;
import ru.urfu.service.fsm.checkin.CheckinKeyboardFactory;
import ru.urfu.service.fsm.checkin.CheckinSession;
import ru.urfu.service.fsm.checkin.CheckinStep;
import ru.urfu.service.fsm.stats.StatsFormatter;
import ru.urfu.service.fsm.stats.StatsFsmService;
import ru.urfu.service.fsm.stats.StatsKeyboard;
import ru.urfu.service.fsm.stats.StatsSession;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Тестирование координатора диалоговых сессий.
 */
class SessionCoordinatorTest {

    /**
     * Хранилище открытых сессий.
     */
    private InMemorySessionStore sessionStore;

    /**
     * Репозиторий записей настроения.
     */
    private InMemoryMoodRepository moodRepository;

    /**
     * Сервис диалога чекина.
     */
    private CheckinFsmService checkinFsmService;

    /**
     * Сервис диалога статистики.
     */
    private StatsFsmService statsFsmService;

    /**
     * Тестируемый координатор.
     */
    private SessionCoordinator coordinator;

    /**
     * Идентификатор тестового пользователя.
     */
    private UUID userId;

    /**
     * Создаёт координатор с реальными FSM-сервисами на in-memory зависимостях.
     */
    @BeforeEach
    void setUp() {
        sessionStore = new InMemorySessionStore();
        moodRepository = new InMemoryMoodRepository();
        Clock clock = Clock.fixed(
                Instant.parse("2026-11-02T12:00:00Z"),
                ZoneOffset.UTC
        );
        checkinFsmService = new CheckinFsmService(
                moodRepository,
                clock,
                new CheckinKeyboardFactory()
        );
        statsFsmService = new StatsFsmService(
                moodRepository,
                new MoodAnalyticsService(),
                clock,
                new StatsFormatter(),
                new StatsKeyboard()
        );
        coordinator = new SessionCoordinator(
                sessionStore,
                checkinFsmService,
                statsFsmService
        );
        userId = UUID.randomUUID();
    }

    /**
     * Проверяет, что старт чекина создаёт и сохраняет сессию чекина.
     */
    @Test
    void testStartCheckinStoresCheckinSession() {
        BotResponse response = coordinator.start(userId, DialogType.CHECKIN);

        Assertions.assertEquals("Введите оценку от 1 до 10", response.text());
        Assertions.assertTrue(response.keyboard().isPresent());
        Assertions.assertTrue(coordinator.hasActiveSession(userId));

        UserSession session = sessionStore.findById(userId).orElseThrow();

        Assertions.assertInstanceOf(CheckinSession.class, session);
        CheckinSession checkinSession = (CheckinSession) session;
        Assertions.assertEquals(userId, checkinSession.userId());
        Assertions.assertEquals(CheckinStep.SCORE, checkinSession.step());
    }

    /**
     * Проверяет, что старт статистики создаёт и сохраняет сессию статистики.
     */
    @Test
    void testStartStatsStoresStatsSession() {
        BotResponse response = coordinator.start(userId, DialogType.STATS);

        Assertions.assertEquals("Выберите период статистики:", response.text());
        Assertions.assertTrue(response.keyboard().isPresent());
        Assertions.assertTrue(coordinator.hasActiveSession(userId));

        UserSession session = sessionStore.findById(userId).orElseThrow();

        Assertions.assertInstanceOf(StatsSession.class, session);
        Assertions.assertEquals(userId, session.userId());
    }

    /**
     * Проверяет, что повторный старт заменяет сессию другого типа.
     */
    @Test
    void testStartReplacesExistingSession() {
        coordinator.start(userId, DialogType.CHECKIN);

        coordinator.start(userId, DialogType.STATS);

        UserSession session = sessionStore.findById(userId).orElseThrow();

        Assertions.assertInstanceOf(StatsSession.class, session);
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
     * Проверяет, что ввод в сессии чекина передаётся в FSM чекина
     * и обновляет сохранённую сессию.
     */
    @Test
    void testHandleCheckinInputUpdatesSession() {
        coordinator.start(userId, DialogType.CHECKIN);

        BotResponse response = coordinator.handle(userId, "7");

        Assertions.assertEquals("""
                Выберете сферу из предложенных:
                Дела, Общение, Здоровье, Отдых
                """, response.text());

        CheckinSession session = (CheckinSession) sessionStore.findById(userId).orElseThrow();

        Assertions.assertEquals(CheckinStep.SPHERE, session.step());
        Assertions.assertEquals(7, session.score());
    }

    /**
     * Проверяет, что ввод в сессии статистики передаётся в FSM статистики
     * и завершённая сессия удаляется.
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
     * Проверяет, что отмена чекина удаляет сессию и не сохраняет запись.
     */
    @Test
    void testHandleCheckinRejectFinishesSession() {
        coordinator.start(userId, DialogType.CHECKIN);
        coordinator.handle(userId, "7");
        coordinator.handle(userId, "Дела");
        coordinator.handle(userId, "заметка");

        BotResponse response = coordinator.handle(userId, "/reject");

        Assertions.assertEquals("Сессия завершена без сохранения отметки",
                response.text());
        Assertions.assertFalse(coordinator.hasActiveSession(userId));
        Assertions.assertTrue(moodRepository.findLast(userId, 10).isEmpty());
    }

    /**
     * Проверяет, что /exit отменяет активный диалог независимо от регистра
     * и пробелов по краям.
     */
    @Test
    void testHandleExitCancelsSession() {
        coordinator.start(userId, DialogType.CHECKIN);

        BotResponse response = coordinator.handle(userId, "  /EXIT  ");

        Assertions.assertEquals("Диалог отменён.", response.text());
        Assertions.assertFalse(coordinator.hasActiveSession(userId));
        Assertions.assertTrue(sessionStore.findById(userId).isEmpty());
    }

    /**
     * Проверяет, что сессии разных пользователей не влияют друг на друга.
     */
    @Test
    void testSessionsOfDifferentUsersAreIndependent() {
        UUID anotherUserId = UUID.randomUUID();

        coordinator.start(userId, DialogType.CHECKIN);
        coordinator.start(anotherUserId, DialogType.STATS);

        coordinator.handle(userId, "7");

        CheckinSession firstSession =
                (CheckinSession) sessionStore.findById(userId).orElseThrow();
        StatsSession secondSession =
                (StatsSession) sessionStore.findById(anotherUserId).orElseThrow();

        Assertions.assertEquals(CheckinStep.SPHERE, firstSession.step());
        Assertions.assertEquals(anotherUserId, secondSession.userId());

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

        sessionStore.save(new CheckinSession(userId));

        Assertions.assertTrue(coordinator.hasActiveSession(userId));

        sessionStore.remove(userId);

        Assertions.assertFalse(coordinator.hasActiveSession(userId));
    }

    /**
     * Проверяет, что неподдерживаемый тип сессии приводит к исключению.
     */
    @Test
    void testHandleUnsupportedSessionTypeThrows() {
        UserSession unsupportedSession = new UserSession() {
            @Override
            public UUID userId() {
                return SessionCoordinatorTest.this.userId;
            }
        };
        sessionStore.save(unsupportedSession);

        IllegalStateException exception = Assertions.assertThrows(
                IllegalStateException.class,
                () -> coordinator.handle(userId, "7")
        );

        Assertions.assertTrue(
                exception.getMessage().startsWith("Неподдерживаемый тип сессии:")
        );
    }

    /**
     * Проверяет, что конструктор отклоняет {@code null}-хранилище сессий.
     */
    @Test
    void testConstructorRejectsNullSessionStore() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> new SessionCoordinator(null, checkinFsmService, statsFsmService)
        );

        Assertions.assertEquals("sessionStore не может быть null", exception.getMessage());
    }

    /**
     * Проверяет, что конструктор отклоняет {@code null}-сервис чекина.
     */
    @Test
    void testConstructorRejectsNullCheckinFsm() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> new SessionCoordinator(sessionStore, null, statsFsmService)
        );

        Assertions.assertEquals("checkinFsm не может быть null", exception.getMessage());
    }

    /**
     * Проверяет, что конструктор отклоняет {@code null}-сервис статистики.
     */
    @Test
    void testConstructorRejectsNullStatsFsm() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> new SessionCoordinator(sessionStore, checkinFsmService, null)
        );

        Assertions.assertEquals("statsFsm не может быть null", exception.getMessage());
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
