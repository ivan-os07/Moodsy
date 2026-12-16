package ru.urfu.service.fsm.stats;

import ru.urfu.application.BotResponse;

import ru.urfu.model.MoodEntry;
import ru.urfu.repository.MoodRepository;
import ru.urfu.service.analytics.MoodAnalyticsService;
import ru.urfu.service.analytics.MoodStatistics;
import ru.urfu.service.analytics.StatisticsPeriod;
import ru.urfu.service.fsm.SessionStore;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;

/**
 * Управляет диалогом команды /stats
 * предлагает выбрать период, обрабатывает выбор
 * и формирует статистику за указанный период
 */
public class StatsHandler {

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
     * Хранилище открытых диалоговых сессий.
     */
    private final SessionStore sessionStore;

    /**
     * Создаёт обработчик диалога статистики.
     *
     * @param moodRepository   репозиторий для отметок
     * @param analyticsService сервис для расчёта статистики
     * @param clock            источник времени
     * @param statsFormatter   форматтер статистики
     * @param statsKeyboard    фабрика клавиатуры статистики
     * @param sessionStore     хранилище открытых диалоговых сессий
     */
    public StatsHandler(
            MoodRepository moodRepository,
            MoodAnalyticsService analyticsService,
            Clock clock,
            StatsFormatter statsFormatter,
            StatsKeyboard statsKeyboard,
            SessionStore sessionStore
    ) {
        this.moodRepository = Objects.requireNonNull(moodRepository, "moodRepository не может быть null");
        this.moodAnalyticsService = Objects.requireNonNull(analyticsService, "analyticsService не может быть null");
        this.clock = Objects.requireNonNull(clock, "clock не может быть null")
                .withZone(ZoneOffset.ofHours(3));
        this.statsFormatter = Objects.requireNonNull(statsFormatter, "statsFormatter не может быть null");
        this.statsKeyboard = Objects.requireNonNull(statsKeyboard, "statsKeyboard не может быть null");
        this.sessionStore = Objects.requireNonNull(sessionStore, "sessionStore не может быть null");
    }

    /**
     * Запускает новый диалог статистики, сохраняет сессию и предлагает выбрать период.
     *
     * @param userId идентификатор пользователя
     * @return ответ с предложением выбрать период и клавиатурой
     * @throws NullPointerException если {@code userId} равен {@code null}
     */
    public BotResponse start(UUID userId) {
        StatsSession statsSession = new StatsSession(userId);
        sessionStore.save(statsSession);
        return new BotResponse(PERIOD_MESSAGE, statsKeyboard.create());
    }

    /**
     * Обрабатывает ввод периода статистики в рамках текущей сессии пользователя.
     *
     * @param session текущая сессия статистики
     * @param text    выбранный период
     * @return ответ с рассчитанной статистикой либо сообщением об ошибке
     * @throws NullPointerException если {@code session} равна {@code null}
     */
    public BotResponse handle(StatsSession session, String text) {
        Objects.requireNonNull(session, "session не может быть null");
        String input = text == null ? "" : text.trim();
        StatisticsPeriod period = findPeriod(input);

        if (period == null) {
            sessionStore.save(session);
            return new BotResponse(PERIOD_ERROR, statsKeyboard.create());
        }
        String response = calculateStatistics(session.userId(), period);
        sessionStore.remove(session.userId());
        return new BotResponse(response);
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
