package ru.urfu.transport.discord;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class DiscordMessageText {
    static final int MAX_LENGHT = 2000;
    private static final String EMPTY_PLACEHOLDER = "...";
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

    String truncate(String text) {
        Objects.requireNonNull(text, "text не может быть null");
        if (text.isBlank()){
            return EMPTY_PLACEHOLDER;
        }
        if (text.length() <= MAX_LENGHT){
            return text;
        }
        int cut = MAX_LENGHT - 1;
        if (Character.isHighSurrogate(text.charAt(cut-1))){
            cut--;
        }
        return text.substring(0, cut) + "...";
    }
}
