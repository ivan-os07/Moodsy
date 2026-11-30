package ru.urfu.transport.discord;

import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import ru.urfu.application.Keyboard;
import ru.urfu.application.KeyboardButton;
import ru.urfu.application.KeyboardRow;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class DiscordKeyboardFactory {
    static final int MAX_BUTTONS_IN_ROW = 5;
    static final int MAX_ROWS = 5;
    static final int MAX_LABEL_LENGTH = 80;
    static final int MAX_ACTION_LENGTH = 100;
    public List<ActionRow> createRows(Keyboard keyboard) {
        Objects.requireNonNull(keyboard, "keyboard не может быть null");
        List<ActionRow> rows = new ArrayList<>();
        for (KeyboardRow row : keyboard.rows()){
            List<KeyboardButton> buttons = row.buttons();
            for (int from = 0; from < buttons.size(); from +=  MAX_BUTTONS_IN_ROW){
                int to = Math.min(from + MAX_BUTTONS_IN_ROW, buttons.size());
                List<Button> discordButtons = new ArrayList<>();
                for (KeyboardButton button : buttons.subList(from, to)){
                    discordButtons.add(createButton(button));
                }
                rows.add(ActionRow.of(discordButtons));
            }
        }
        if (rows.size() > MAX_ROWS){
            throw new IllegalArgumentException("Клавиатура не помещается");

        }
        return List.copyOf(rows);
    }
    private Button createButton(KeyboardButton button){
        if (button.action().length() > MAX_ACTION_LENGTH){
            throw new IllegalArgumentException("Действие кнопки не помещается");
        }
        String lable = button.label().length() > MAX_LABEL_LENGTH
                ? button.label().substring(0, MAX_LABEL_LENGTH - 3) + "..."
                : button.label();
        return Button.secondary(button.action(), lable);

    }
}
