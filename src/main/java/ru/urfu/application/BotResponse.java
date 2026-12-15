package ru.urfu.application;

import java.util.Objects;

/**
 * Единый ответ ядра бота для транспортного слоя:
 * текст сообщения и необязательная клавиатура.
 *
 * @param text     текст ответа пользователю
 * @param keyboard клавиатура для отображения; {@code null}, если клавиатура не нужна
 */
public record BotResponse(String text, Keyboard keyboard) {

    /**
     * Проверяет обязательное поле текста ответа.
     *
     * @throws NullPointerException если {@code text} равен {@code null}
     */
    public BotResponse {
        Objects.requireNonNull(text, "text не может быть null");
    }

    /**
     * Создаёт текстовый ответ без клавиатуры.
     *
     * @param text текст ответа пользователю
     * @throws NullPointerException если {@code text} равен {@code null}
     */
    public BotResponse(String text) {
        this(text, null);
    }
}