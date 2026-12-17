package ru.urfu.service.fsm;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.urfu.application.BotResponse;
import ru.urfu.repository.inmemory.InMemoryMoodRepository;
import ru.urfu.service.fsm.checkin.ScoreState;
import ru.urfu.service.fsm.checkin.SphereState;
import ru.urfu.service.fsm.stats.StatsPeriodState;
import ru.urfu.service.fsm.verify.VerifyCodeState;
import ru.urfu.service.link.LinkCodeStore;
import ru.urfu.service.link.LinkService;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;


/**
 * Тестирование координатора диалогов {@link SessionService}.
 */
class SessionServiceTest {

    /**
     * Хранилище состояний диалогов.
     */
    private InMemorySessionStore sessionStore;

    /**
     * Репозиторий записей настроения.
     */
    private InMemoryMoodRepository moodRepository;


    /**
     * Тестируемый координатор.
     */
    private SessionService coordinator;

    /**
     * Идентификатор тестового пользователя.
     */
    private UUID userId;
    /**
     * Источник текущего времени
     */
    private Clock clock = Clock.fixed(
            Instant.parse("2026-11-02T12:00:00Z"),
            ZoneOffset.UTC
    );
    /**
     * Сервис связывания аккаунтов
     */
    LinkService linkService = new LinkService(new LinkCodeStore(), (_, _) -> true);
    /**
     * Создаёт координатор с реальными входными состояниями на in-memory зависимостях.
     */
    @BeforeEach
    void setUp() {
        sessionStore = new InMemorySessionStore();
        moodRepository = new InMemoryMoodRepository();

        coordinator = new SessionService(sessionStore, moodRepository, clock, linkService);
        userId = UUID.randomUUID();
    }

    /**
     * Проверяет, что старт чекина сохраняет состояние ожидания оценки.
     */
    @Test
    void testStartCheckinStoresScoreState() {
        BotResponse response = coordinator.handle(userId, "", DialogType.CHECKIN);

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
        BotResponse response = coordinator.handle(userId, "", DialogType.STATS);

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
        BotResponse response = coordinator.handle(userId, "", DialogType.VERIFY);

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
        coordinator.handle(userId, "", DialogType.VERIFY);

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
        coordinator.handle(userId, "", DialogType.CHECKIN);

        coordinator.handle(userId, "", DialogType.STATS);

        DialogState state = sessionStore.findById(userId).orElseThrow();

        Assertions.assertInstanceOf(StatsPeriodState.class, state);
        Assertions.assertTrue(coordinator.hasActiveSession(userId));
    }

    /**
     * Проверяет, что ввод без открытой сессии вызывает исключение.
     */
    @Test
    void testHandleWithoutActiveSessionReturnsNoSession() {

        IllegalStateException exception = Assertions.assertThrows(
                IllegalStateException.class,
                () -> coordinator.handle(userId, "7")
        );
        Assertions.assertEquals("Активный диалог не найден для пользователя: " + userId, exception.getMessage());
        Assertions.assertFalse(coordinator.hasActiveSession(userId));
    }

    /**
     * Проверяет, что ввод оценки в диалоге чекина переводит состояние в {@link SphereState}.
     */
    @Test
    void testHandleCheckinInputUpdatesState() {
        coordinator.handle(userId, "", DialogType.CHECKIN);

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
        coordinator.handle(userId, "", DialogType.STATS);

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
        coordinator.handle(userId, "", DialogType.CHECKIN);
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

        coordinator.handle(userId, "", DialogType.CHECKIN);
        coordinator.handle(anotherUserId, "", DialogType.STATS);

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
        coordinator.handle(userId, "", DialogType.CHECKIN);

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
     * Проверяет, что конструктор отклоняет {@code null}-хранилище состояний.
     */
    @Test
    void testConstructorRejectsNullSessionStore() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> new SessionService(null, moodRepository, clock, linkService)
        );

        Assertions.assertEquals("sessionStore не может быть null", exception.getMessage());
    }

    /**
     * Проверяет, что конструктор отклоняет {@code null}- хранилище отметок.
     */
    @Test
    void testConstructorRejectsNullMoodRepository() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> new SessionService(sessionStore, null, clock, linkService)
        );

        Assertions.assertEquals("moodRepository не может быть null", exception.getMessage());
    }

    /**
     * Проверяет, что конструктор отклоняет {@code null}-часы.
     */
    @Test
    void testConstructorRejectsNullClock() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> new SessionService(sessionStore, moodRepository, null, linkService)
        );


        Assertions.assertEquals("clock не может быть null", exception.getMessage());
    }

    /**
     * Проверяет, что конструктор отклоняет {@code null}-сервис линковки.
     */
    @Test
    void testConstructorRejectsNullLinkService() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> new SessionService(sessionStore, moodRepository, clock, null)
        );


        Assertions.assertEquals("linkService не может быть null", exception.getMessage());
    }

    /**
     * Проверяет, что старт с {@code null}-идентификатором пользователя
     * вызывает {@link NullPointerException}.
     */
    @Test
    void testStartRejectsNullUserId() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> coordinator.handle(null, "", DialogType.CHECKIN)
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
                () -> coordinator.handle(userId, "", null)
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

    /**
     * Тестируем заявленную инвариантность
     */
    @Test
    void everyDialogTypeHasRegisteredEntryState() {
        for (DialogType type : DialogType.values()) {
            Assertions.assertDoesNotThrow(
                    () -> coordinator.handle(UUID.randomUUID(), "", type),
                    "Не зарегистрировано входное состояние для " + type
            );
        }
    }
}
