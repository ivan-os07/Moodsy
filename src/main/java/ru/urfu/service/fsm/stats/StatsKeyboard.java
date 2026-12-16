package ru.urfu.service.fsm.stats;

import ru.urfu.application.Keyboard;
import ru.urfu.application.KeyboardButton;
import ru.urfu.application.KeyboardRow;

import java.util.ArrayList;
import java.util.List;

/**
 * Создает клавиатуру для диалога статистики
 */
public class StatsKeyboard
{

    /**
     * Создает клавиатуру для выбора периода
     * @return клавиатура с выбором периода
     */
    public Keyboard create() {
        List<KeyboardRow> rows = new ArrayList<>();
        rows.add(new KeyboardRow(List.of(
                new KeyboardButton("Неделя", "week"),
                new KeyboardButton("Месяц", "month")
        )));
        rows.add(new KeyboardRow(List.of(
                new KeyboardButton("Отмена", "/exit")
        )));
        return new Keyboard(rows);
    }
}
