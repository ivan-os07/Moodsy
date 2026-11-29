package ru.urfu.service.fsm.stats;

import ru.urfu.application.BotResponse;

import ru.urfu.model.MoodEntry;
import ru.urfu.repository.MoodRepository;
import ru.urfu.service.analytics.MoodAnalyticsService;
import ru.urfu.service.analytics.MoodStatistics;
import ru.urfu.service.analytics.StatisticsPeriod;
import ru.urfu.service.fsm.FsmService;
import ru.urfu.service.fsm.StepTransition;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;

/**
 * Управляет диалогом команды /stats
 * предлагает выбрать период, обрабатывает выбор
 * и формирует статистику за указанный период
 */
public class StatsFsmService implements FsmService<StatsSession> {

    /**
     * Сообщение с предложением выбора статистики
     */
    private static final String PERIOD_MESSAGE = "Выберите период статистики:";
    /**
     * Сообщение об ошибке - выбор неизвестного периода
     */
    private static final String PERIOD_ERROR = "❌ Ошибка: необходимо выбрать один из предложенных периодов";

    /**
     * Сообщение об отсутствии отметок за период
     */
    private static final String NO_ENTRIES = "Записей нет, используйте /checkin";

    /**
     * Репозиторий для хранения отметок пользователя
     */
    private final MoodRepository moodRepository;
    /**
     * Сервис вычисляющий статистику по периоду
     */
    private final MoodAnalyticsService moodAnalyticsService;
    /**
     * Источник времени
     */
    private final Clock clock;
    /**
     * Форматтер статистики
     */
    private final StatsFormatter statsFormatter;
    /**
     * Создание клавиатуры статистики
     */
    private final StatsKeyboard statsKeyboard;

    /**
     * Создает сервис команды статистики
     * @param moodRepository репозиторий для отметок
     * @param analyticsService сервис для расчета статистики
     * @param clock источник времени
     */
    public StatsFsmService(
            MoodRepository moodRepository,
            MoodAnalyticsService analyticsService,
            Clock clock,
            StatsFormatter statsFormatter,
            StatsKeyboard statsKeyboard
    ) {
        this.moodRepository = Objects.requireNonNull(moodRepository, "moodRepository не может быть null");
        this.moodAnalyticsService = Objects.requireNonNull(analyticsService, "analyticsService не может быть null");
        this.clock = Objects.requireNonNull(clock, "clock не может быть null")
                .withZone(ZoneOffset.ofHours(3));
        this.statsFormatter = Objects.requireNonNull(statsFormatter, "statsFormatter не может быть null");
        this.statsKeyboard = Objects.requireNonNull(statsKeyboard, "statsKeyboard не может быть null");
    }

    @Override
    public StepTransition start(UUID userId) {
        StatsSession statsSession = new StatsSession(userId);
        BotResponse response = new BotResponse(PERIOD_MESSAGE, statsKeyboard.create());
        return new StepTransition(response, statsSession);
    }

    @Override
    public StepTransition handle(StatsSession session, String text){
        Objects.requireNonNull(session, "session не может быть null");
        String input = text == null ? "" : text.trim();
        StatisticsPeriod period = findPeriod(input);

        if (period == null) {
            return new StepTransition(new BotResponse(
                    PERIOD_ERROR, statsKeyboard.create()),
                    session
            );
        }
        String response = calculateStatistics(session.userId(), period);
        return new StepTransition(new BotResponse(response));

    }

    /**
     * Получает отметки пользователя за указанный период,
     * вычисляет статистику и формирует ответ
     * @param userId внутренний идентификатор пользователя
     * @param period выбранный период
     * @return статистика или сообщение об отсутствии отметок
     */
    private String calculateStatistics(UUID userId, StatisticsPeriod period){
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime from = period.getStart(now);
        LocalDateTime toExclusive = period.getEndExclusive(now);
        List<MoodEntry> entries = moodRepository.findByPeriod(userId, from, toExclusive);
        if (entries.isEmpty()) {
            return NO_ENTRIES;
        }
        MoodStatistics statistics = moodAnalyticsService.calculate(entries);
        return statsFormatter.format(period, from, toExclusive, statistics);
    }
    /**
     * Находит период по аргументу команды
     *
     * @param argument аргумент периода
     * @return найденный период или null, если неизвестный аргумент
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
