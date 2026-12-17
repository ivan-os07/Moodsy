package ru.urfu.service.fsm.verify;

import ru.urfu.application.Keyboard;
import ru.urfu.application.KeyboardButton;
import ru.urfu.application.KeyboardRow;

import java.util.List;

/**
 * Создаёт клавиатуру для диалога подключения новой платформы.
 */
public class VerifyKeyboardFactory {

    /**
     * Действие кнопки выхода из режима привязки.
     */
    public static final String EXIT_MODE_ACTION = "/exit_verify";

    /**
     * Создаёт клавиатуру с одной кнопкой выхода из режима добавления платформы.
     *
     * @return универсальная клавиатура
     */
    public Keyboard createExitKeyboard() {
        return new Keyboard(List.of(
                new KeyboardRow(List.of(
                        new KeyboardButton("Выйти из режима", EXIT_MODE_ACTION)
                ))
        ));
    }
}