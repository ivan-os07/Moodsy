package ru.urfu.service.fsm.stats;

import ru.urfu.application.BotResponse;
import ru.urfu.model.MoodEntry;
import ru.urfu.repository.MoodRepository;
import ru.urfu.service.analytics.MoodAnalyticsService;
import ru.urfu.service.analytics.MoodStatistics;
import ru.urfu.service.analytics.StatisticsPeriod;
import ru.urfu.service.fsm.DialogState;
import ru.urfu.service.fsm.SessionStore;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Состояние ожидания выбора периода статистики.
 * При корректном выборе формирует статистику и завершает диалог,
 * при некорректном — остаётся в этом же состоянии.
 */
public class StatsPeriodState implements DialogState {

    /**
     * Сообщение об ошибке: выбран неизвестный период.
     */
    private static final String PERIOD_ERROR = "❌ Ошибка: необходимо выбрать один из предложенных периодов";

    /**
     * Сообщение об отсутствии отметок за период.
     */
    private static final String NO_ENTRIES = "Записей нет, используйте /checkin";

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
     * Источник времени, приведённый к московскому (UTC+3).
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
     * Создаёт состояние выбора периода статистики.
     *
     * @param sessionStore     хранилище состояний диалогов
     * @param moodRepository   репозиторий отметок
     * @param analyticsService сервис расчёта статистики
     * @param clock            источник времени; время приводится к московскому (UTC+3)
     * @param statsFormatter   форматтер статистики
     * @param statsKeyboard    фабрика клавиатуры выбора периода
     * @throws NullPointerException если любой из аргументов равен {@code null}
     */
    public StatsPeriodState(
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
        this.clock = Objects.requireNonNull(clock, "clock не может быть null")
                .withZone(ZoneOffset.ofHours(3));
        this.statsFormatter = Objects.requireNonNull(statsFormatter, "statsFormatter не может быть null");
        this.statsKeyboard = Objects.requireNonNull(statsKeyboard, "statsKeyboard не может быть null");
    }

    @Override
    public BotResponse handle(UUID userId, String input) {
        Objects.requireNonNull(userId, "userId не может быть null");
        Objects.requireNonNull(input, "input не может быть null");

        StatisticsPeriod period = findPeriod(input.trim());
        if (period == null) {
            return new BotResponse(PERIOD_ERROR, statsKeyboard.create());
        }

        String text = calculateStatistics(userId, period);
        sessionStore.remove(userId);
        return new BotResponse(text);
    }

    /**
     * Получает отметки пользователя за период, вычисляет статистику и формирует текст ответа.
     *
     * @param userId идентификатор пользователя
     * @param period выбранный период
     * @return статистика или сообщение об отсутствии отметок
     */
    private String calculateStatistics(UUID userId, StatisticsPeriod period) {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime from = period.getStart(now);
        LocalDateTime toExclusive = period.getEndExclusive(now);
        List<MoodEntry> entries = moodRepository.findByPeriod(userId, from, toExclusive);
        if (entries.isEmpty()) {
            return NO_ENTRIES;
        }
        MoodStatistics statistics = analyticsService.calculate(entries);
        return statsFormatter.format(period, from, toExclusive, statistics);
    }

    /**
     * Находит период по введённому значению.
     *
     * @param argument введённое значение периода
     * @return найденный период или {@code null}, если значение неизвестно
     */
    private StatisticsPeriod findPeriod(String argument) {
        for (StatisticsPeriod period : StatisticsPeriod.values()) {
            if (period.getArgument().equalsIgnoreCase(argument)) {
                return period;
            }
        }
        return null;
    }
}