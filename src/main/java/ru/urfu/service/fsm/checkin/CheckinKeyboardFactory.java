package ru.urfu.service.fsm.checkin;

import ru.urfu.application.Keyboard;
import ru.urfu.application.KeyboardButton;
import ru.urfu.application.KeyboardRow;
import ru.urfu.model.Sphere;

import java.util.List;

/**
 * Создаёт универсальные клавиатуры для каждого шага диалога чекина.
 */
public class CheckinKeyboardFactory {

    /**
     * Команда отмены диалога без сохранения.
     */
    private final String CMD_EXIT = "/exit";

    /**
     * Команда возврата на предыдущий шаг.
     */
    private final String CMD_BACK = "/back";

    /**
     * Команда пропуска ввода заметки.
     */
    private final String CMD_SKIP = "/skip";

    /**
     * Команда подтверждения и сохранения записи.
     */
    private final String CMD_APPROVE = "/approve";

    /**
     * Создаёт клавиатуру для шага выбора оценки (от 1 до 10 и кнопка отмены).
     *
     * @return клавиатура шага выбора оценки
     */
    public Keyboard createScoreKeyboard() {
        return new Keyboard(List.of(
                new KeyboardRow(List.of(
                        new KeyboardButton("1", "1"),
                        new KeyboardButton("2", "2"),
                        new KeyboardButton("3", "3"),
                        new KeyboardButton("4", "4"),
                        new KeyboardButton("5", "5")
                )),
                new KeyboardRow(List.of(
                        new KeyboardButton("6", "6"),
                        new KeyboardButton("7", "7"),
                        new KeyboardButton("8", "8"),
                        new KeyboardButton("9", "9"),
                        new KeyboardButton("10", "10")
                )),
                new KeyboardRow(List.of(
                        new KeyboardButton("Отмена", CMD_EXIT)
                ))
        ));
    }

    /**
     * Создаёт клавиатуру для шага выбора сферы (все доступные сферы и навигация).
     *
     * @return клавиатура шага выбора сферы
     */
    public Keyboard createSphereKeyboard() {
        return new Keyboard(List.of(
                new KeyboardRow(List.of(
                        new KeyboardButton(Sphere.WORK.getDisplayName(), Sphere.WORK.getDisplayName()),
                        new KeyboardButton(Sphere.SOCIAL.getDisplayName(), Sphere.SOCIAL.getDisplayName())
                )),
                new KeyboardRow(List.of(
                        new KeyboardButton(Sphere.HEALTH.getDisplayName(), Sphere.HEALTH.getDisplayName()),
                        new KeyboardButton(Sphere.REST.getDisplayName(), Sphere.REST.getDisplayName())
                )),
                new KeyboardRow(List.of(
                        new KeyboardButton("Назад", CMD_BACK),
                        new KeyboardButton("Отмена", CMD_EXIT)
                ))
        ));
    }

    /**
     * Создаёт клавиатуру для шага ввода заметки (пропуск и навигация).
     *
     * @return клавиатура шага ввода заметки
     */
    public Keyboard createNoteKeyboard() {
        return new Keyboard(List.of(
                new KeyboardRow(List.of(
                        new KeyboardButton("Пропустить", CMD_SKIP)
                )),
                new KeyboardRow(List.of(
                        new KeyboardButton("Назад", CMD_BACK),
                        new KeyboardButton("Отмена", CMD_EXIT)
                ))
        ));
    }

    /**
     * Создаёт клавиатуру для шага предпросмотра (сохранение, возврат и отмена).
     *
     * @return клавиатура шага предпросмотра
     */
    public Keyboard createPreviewKeyboard() {
        return new Keyboard(List.of(
                new KeyboardRow(List.of(
                        new KeyboardButton("✅ Сохранить", CMD_APPROVE)
                )),
                new KeyboardRow(List.of(
                        new KeyboardButton("Назад", CMD_BACK),
                        new KeyboardButton("Отмена", CMD_EXIT)
                ))
        ));
    }
}