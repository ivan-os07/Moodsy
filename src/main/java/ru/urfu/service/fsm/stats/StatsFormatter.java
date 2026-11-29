package ru.urfu.service.fsm.stats;

import ru.urfu.model.MoodEntry;
import ru.urfu.service.analytics.MoodStatistics;
import ru.urfu.service.analytics.StatisticsPeriod;

import java.text.DecimalFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Формирует текст статистики для ответа пользователю
 */
public class StatsFormatter {
    /**
     * Шаблон для отображения календарных дат
     */
    private final DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    /**
     * Шаблон для отображения даты и времени
     */
    private final DateTimeFormatter dateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

    /**
     * Формирует итоговое сообщение пользователю
     *
     * @param period      выбранный календарный период
     * @param from        начало периода включительно
     * @param toExclusive конец периода исключительно
     * @param statistics  рассчитанные показатели
     * @return текст статистики для пользователя
     */
    public String format(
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
