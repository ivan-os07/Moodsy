package ru.urfu.application;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Тестируем единый ответ ядра бота {@link BotResponse}.
 */
class BotResponseTest {

    /**
     * Проверяет, что конструктор с одним аргументом отклоняет {@code null} в тексте.
     */
    @Test
    void testRejectNullTextInSingleArgConstructor() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> new BotResponse(null)
        );

        Assertions.assertEquals("text не может быть null", exception.getMessage());
    }

    /**
     * Проверяет, что конструктор с двумя аргументами отклоняет {@code null} в тексте.
     */
    @Test
    void testRejectNullTextInTwoArgConstructor() {
        Keyboard keyboard = new Keyboard(List.of(
                new KeyboardRow(List.of(
                        new KeyboardButton("Неделя", "week")
                ))
        ));

        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> new BotResponse(null, keyboard)
        );

        Assertions.assertEquals("text не может быть null", exception.getMessage());
    }

    /**
     * Проверяет, что конструктор с одним аргументом задаёт {@code null} для клавиатуры.
     */
    @Test
    void testSingleArgConstructorSetsNullKeyboard() {
        BotResponse response = new BotResponse("Привет");

        Assertions.assertEquals("Привет", response.text());
        Assertions.assertNull(response.keyboard());
    }

    /**
     * Проверяет, что конструктор с двумя аргументами сохраняет переданную клавиатуру.
     */
    @Test
    void testTwoArgConstructorStoresKeyboard() {
        Keyboard keyboard = new Keyboard(List.of(
                new KeyboardRow(List.of(
                        new KeyboardButton("Неделя", "week")
                ))
        ));

        BotResponse response = new BotResponse("Привет", keyboard);

        Assertions.assertEquals("Привет", response.text());
        Assertions.assertSame(keyboard, response.keyboard());
    }

    /**
     * Проверяет, что конструктор с двумя аргументами допускает {@code null} для клавиатуры.
     */
    @Test
    void testTwoArgConstructorAllowsNullKeyboard() {
        BotResponse response = new BotResponse("Привет", null);

        Assertions.assertEquals("Привет", response.text());
        Assertions.assertNull(response.keyboard());
    }
}
