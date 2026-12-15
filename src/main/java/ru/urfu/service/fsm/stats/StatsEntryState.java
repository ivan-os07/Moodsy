package ru.urfu.service.fsm.stats;

import ru.urfu.application.BotResponse;
import ru.urfu.repository.MoodRepository;
import ru.urfu.service.analytics.MoodAnalyticsService;
import ru.urfu.service.fsm.DialogState;
import ru.urfu.service.fsm.SessionStore;

import java.time.Clock;
import java.util.Objects;
import java.util.UUID;

/**
 * Входное состояние сценария {@code /stats}.
 * Переводит пользователя на шаг выбора периода и предлагает выбрать период.
 */
public class StatsEntryState implements DialogState {

    /**
     * Сообщение с предложением выбора периода статистики.
     */
    private static final String PERIOD_MESSAGE = "Выберите период статистики:";

    /**
     * Хранилище состояний диалогов.
     */
    private final SessionStore sessionStore;

    /**
     * Репозиторий отметок пользователя.
     */
    private final MoodRepository moodRepository;

    /**
     * Сервис, вычисляющий статистику по отметкам.
     */
    private final MoodAnalyticsService analyticsService;

    /**
     * Источник времени.
     */
    private final Clock clock;

    /**
     * Форматтер статистики.
     */
    private final StatsFormatter statsFormatter;

    /**
     * Фабрика клавиатуры выбора периода.
     */
    private final StatsKeyboard statsKeyboard;

    /**
     * Создаёт входное состояние сценария статистики.
     *
     * @param sessionStore     хранилище состояний диалогов
     * @param moodRepository   репозиторий отметок
     * @param analyticsService сервис расчёта статистики
     * @param clock            источник времени
     * @param statsFormatter   форматтер статистики
     * @param statsKeyboard    фабрика клавиатуры выбора периода
     * @throws NullPointerException если любой из аргументов равен {@code null}
     */
    public StatsEntryState(
            SessionStore sessionStore,
            MoodRepository moodRepository,
            MoodAnalyticsService analyticsService,
            Clock clock,
            StatsFormatter statsFormatter,
            StatsKeyboard statsKeyboard
    ) {
        this.sessionStore = Objects.requireNonNull(sessionStore, "sessionStore не может быть null");
        this.moodRepository = Objects.requireNonNull(moodRepository, "moodRepository не может быть null");
        this.analyticsService = Objects.requireNonNull(analyticsService, "analyticsService не может быть null");
        this.clock = Objects.requireNonNull(clock, "clock не может быть null");
        this.statsFormatter = Objects.requireNonNull(statsFormatter, "statsFormatter не может быть null");
        this.statsKeyboard = Objects.requireNonNull(statsKeyboard, "statsKeyboard не может быть null");
    }

    @Override
    public BotResponse handle(UUID userId, String input) {
        Objects.requireNonNull(userId, "userId не может быть null");
        Objects.requireNonNull(input, "input не может быть null");
        DialogState nextState = new StatsPeriodState(
                sessionStore, moodRepository, analyticsService, clock, statsFormatter, statsKeyboard
        );
        sessionStore.save(userId, nextState);
        return new BotResponse(PERIOD_MESSAGE, statsKeyboard.create());
    }
}