package ru.urfu.transport.discord;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Тестируем подгонку текста под ограничения Discord
 */
class DiscordMessageTextTest {
    DiscordMessageText discordMessageText = new DiscordMessageText();

    /**
     * Тестируем, что короткий текст не изменяется.
     */
    @Test
    void testShortTextStaysAsIs() {
        Assertions.assertEquals(List.of("привет"), discordMessageText.split("привет", 2000));
        Assertions.assertEquals("привет", discordMessageText.truncate("привет"));
    }

    /**
     * Тестируем замену пустого текста на символ-заполнитель
     */
    @Test
    void testBlankTextIsReplacedWithPlaceholder() {
        Assertions.assertEquals(List.of("…"), discordMessageText.split("   ", 2000));
        Assertions.assertEquals("…", discordMessageText.truncate(""));
    }

    /**
     * Тестируем разделение длинного текста по переносам строк
     */
    @Test
    void testLongTextIsSplitByLines() {
        String text = "aaaa\nbbbb\ncccc";

        List<String> parts = discordMessageText.split(text, 9);

        Assertions.assertEquals(List.of("aaaa\nbbbb", "cccc"), parts);
    }

    /**
     * Тестируем разделение текста без переносов строк по ограничению длины
     */
    @Test
    void testTextWithoutNewlinesIsCutByLimit() {
        List<String> parts = discordMessageText.split("a".repeat(25), 10);

        Assertions.assertEquals(
                List.of("a".repeat(10), "a".repeat(10), "a".repeat(5)),
                parts
        );
    }

    /**
     * Тестируем, что все части текста укладываются в ограничение длины
     * и исходный текст не теряется
     */
    @Test
    void testEveryPartFitsIntoLimitAndNoTextIsLost() {
        String text = ("строка с текстом ".repeat(10) + "\n").repeat(40);

        List<String> parts = discordMessageText.split(
                text,
                DiscordMessageText.MAX_LENGTH
        );

        Assertions.assertTrue(parts.size() > 1);

        parts.forEach(part ->
                Assertions.assertTrue(part.length() <= DiscordMessageText.MAX_LENGTH)
        );

        Assertions.assertEquals(
                text.replace("\n", "").replace(" ", ""),
                String.join("", parts).replace("\n", "").replace(" ", "")
        );
    }

    /**
     * Тестируем, что разделение текста не разрывает суррогатные пары эмодзи
     */
    @Test
    void testEmojiIsNotCutInHalf() {
        List<String> parts = discordMessageText.split("\uD83C\uDFCE\uFE0F".repeat(5), 3);

        Assertions.assertEquals(
                List.of("\uD83C\uDFCE\uFE0F", "\uD83C\uDFCE\uFE0F", "\uD83C\uDFCE\uFE0F", "\uD83C\uDFCE\uFE0F", "\uD83C\uDFCE\uFE0F"),
                parts
        );
    }

    /**
     * Тестируем обрезание длинного текста с добавлением многоточия
     */
    @Test
    void testTruncateCutsLongTextWithEllipsis() {
        String truncated = discordMessageText.truncate("a".repeat(3000));

        Assertions.assertEquals(DiscordMessageText.MAX_LENGTH, truncated.length());
        Assertions.assertTrue(truncated.endsWith("…"));
    }

    /**
     * Тестируем отклонение недопустимых аргументов с проверкой
     * типа исключения и текста сообщения
     */
    @Test
    void testInvalidArgumentsAreRejected() {
        NullPointerException splitNullException = Assertions.assertThrows(
                NullPointerException.class,
                () -> discordMessageText.split(null, 10)
        );
        Assertions.assertEquals("text не может быть null", splitNullException.getMessage());

        NullPointerException truncateNullException = Assertions.assertThrows(
                NullPointerException.class,
                () -> discordMessageText.truncate(null)
        );
        Assertions.assertEquals("text не может быть null", truncateNullException.getMessage());

        IllegalArgumentException limitException = Assertions.assertThrows(
                IllegalArgumentException.class,
                () -> discordMessageText.split("текст", 0)
        );
        Assertions.assertEquals("limit должен быть положительным", limitException.getMessage());
    }
}
