package ru.urfu.service.fsm.stats;

import ru.urfu.application.BotResponse;
import ru.urfu.model.MoodEntry;
import ru.urfu.repository.MoodRepository;
import ru.urfu.service.analytics.MoodAnalyticsService;
import ru.urfu.service.analytics.MoodStatistics;
import ru.urfu.service.analytics.StatisticsPeriod;
import ru.urfu.service.fsm.DialogState;
import ru.urfu.service.fsm.SessionStore;

import java.text.DecimalFormat;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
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
     * Фабрика клавиатуры выбора периода.
     */
    private final StatsKeyboard statsKeyboard;
    /**
     * Шаблон для отображения календарных дат
     */
    private final DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    /**
     * Шаблон для отображения даты и времени
     */
    private final DateTimeFormatter dateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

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
            StatsKeyboard statsKeyboard
    ) {
        this.sessionStore = Objects.requireNonNull(sessionStore, "sessionStore не может быть null");
        this.moodRepository = Objects.requireNonNull(moodRepository, "moodRepository не может быть null");
        this.analyticsService = Objects.requireNonNull(analyticsService, "analyticsService не может быть null");
        this.clock = Objects.requireNonNull(clock, "clock не может быть null")
                .withZone(ZoneOffset.ofHours(3));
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
        return format(period, from, toExclusive, statistics);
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

    /**
     * Формирует итоговое сообщение пользователю
     *
     * @param period      выбранный календарный период
     * @param from        начало периода включительно
     * @param toExclusive конец периода исключительно
     * @param statistics  рассчитанные показатели
     * @return текст статистики для пользователя
     */
    private String format(
            StatisticsPeriod period,
            LocalDateTime from,
            LocalDateTime toExclusive,
            MoodStatistics statistics) {
        DecimalFormat averageFormatter = new DecimalFormat("0.00");

        return "\uD83D\uDCCA Статистика за " +
                period.getDisplayName() +
                " (" +
                from.format(dateFormatter) +
                " - " +
                toExclusive.minusDays(1).format(dateFormatter) +
                ")\n" +
                "Средняя оценка: " +
                averageFormatter.format(statistics.averageScore()) +
                "/10\n" +
                "Лучший день: " +
                formatEntry(statistics.bestDay()) +
                "\n" +
                "Худший день: " +
                formatEntry(statistics.worstDay()) +
                "\n" +
                "Самая частая сфера: " +
                statistics.mostFrequentSphere().getDisplayName() +
                " (" +
                statistics.sphereCount() +
                " " +
                getMarkWord(statistics.sphereCount()) +
                ")";
    }

    /**
     * Формирует дату, время и оценку одной отметки
     *
     * @param entry отметка пользователя
     * @return отформатированный текст
     */
    private String formatEntry(MoodEntry entry) {
        return entry.createdAt().format(dateTimeFormatter)
                + " - " + entry.score() + "/10";
    }


    /**
     * Возвращает правильную форму слова "отметка" для заданного количества
     *
     * @param count количество отметок
     * @return правильная форма слова "отметка"
     */
    private String getMarkWord(int count) {
        int lastTwoDigits = count % 100;
        if (lastTwoDigits >= 11 && lastTwoDigits <= 14) {
            return "отметок";
        }
        int lastDigit = count % 10;
        if (lastDigit == 1) return "отметка";
        if (lastDigit >= 2 && lastDigit <= 4) {
            return "отметки";
        }
        return "отметок";


    }
}