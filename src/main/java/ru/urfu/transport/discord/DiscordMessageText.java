package ru.urfu.transport.discord;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Подгоняет текст ответа под ограничения в Discord:
 * сообщение не длиннее 2000, которое не может быть пустым
 */
public class DiscordMessageText {
    /**
     * Максимальная длина
     */
    static final int MAX_LENGTH = 2000;
    /**
     * Текст, вместо пустого сообщения
     */
    private static final String EMPTY_PLACEHOLDER = "…";

    /**
     * Делит текст на части не длиннее лимита,
     * по возможности по границам строк
     * @param text исходный текст
     * @param limit максимальная длина части
     * @return непустой список непустых частей
     */
    List<String> split(String text, int limit) {
        Objects.requireNonNull(text, "text не может быть null");
        if (limit <=0){
            throw new IllegalArgumentException("limit должен быть положительным");
        }
        if (text.isBlank()){
            return List.of(EMPTY_PLACEHOLDER);
        }
        List<String> parts = new ArrayList<>();
        String rest = text;
        while (rest.length() > limit){
            int cut = rest.lastIndexOf('\n', limit);
            if (cut <= 0){
                cut = limit;
                if (cut > 1 && Character.isHighSurrogate(rest.charAt(cut - 1))) {
                    cut--;
                }
            }

            String part = rest.substring(0, cut);
            if (!part.isBlank()){
                parts.add(part);
            }
            rest = rest.substring(cut);
            if (rest.startsWith("\n")){
                rest = rest.substring(1);
            }
        }
        if (!rest.isBlank()){
            parts.add(rest);
        }
        return parts.isEmpty() ? List.of(EMPTY_PLACEHOLDER) : List.copyOf(parts);
    }

    /**
     * Обрезает текст до лимита Discord
     * @param text исходный текст
     * @return текст, который отправляется один сообщением
     */
    String truncate(String text) {
        Objects.requireNonNull(text, "text не может быть null");
        if (text.isBlank()){
            return EMPTY_PLACEHOLDER;
        }
        if (text.length() <= MAX_LENGTH){
            return text;
        }
        int cut = MAX_LENGTH - 1;
        if (Character.isHighSurrogate(text.charAt(cut-1))){
            cut--;
        }
        return text.substring(0, cut) + "…";
    }
}
