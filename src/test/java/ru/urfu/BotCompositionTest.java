package ru.urfu;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.FieldSource;
import ru.urfu.commands.CommandDispatcher;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

/**
 * Проверяет сборку приложения: регистрацию команд и их совместную работу
 * через диспетчер без транспортного слоя.
 */
class BotCompositionTest {
    /**
     * Зарегистрированные команды.
     */
    private final List<String> COMMANDS = List.of(
            "/start",
            "/help",
            "/checkin",
            "/history",
            "/stats"
    );

    /**
     * Пары «команда — ожидаемый точный ответ» для проверки подключения команд.
     * Static необходим для FieldSource (этот метод принимает только static).
     */
    private static final List<Arguments> COMMAND_RESPONSES = List.of(
            Arguments.of("/start", "Добро пожаловать!"),
            Arguments.of("/help", """
                    Привет! Я бот Moodsy
                    /start - Начать работу
                    /help - Получить помощь и список команд
                    /checkin - Пошаговая отметка настроения
                    /stats - Получить статистику своих отметок
                    /history - Показать историю отметок
                    """),
            Arguments.of("/checkin", "Введите оценку от 1 до 10"),
            Arguments.of("/history", "История пуста. Попробуйте использовать команду /checkin"),
            Arguments.of("/stats", "Выберите период статистики:")
    );


    /**
     * Композитор
     */
    private final BotComposition composition = new BotComposition(
            Clock.fixed(Instant.parse("2026-01-01T12:00:00Z"),
                    ZoneOffset.UTC
            ));

    /**
     * Проверка, что все команды подключены и возвращают ожидаемый ответ.
     *
     * @param key           команда
     * @param expectedReply ожидаемый ответ бота
     */
    @ParameterizedTest
    @FieldSource("COMMAND_RESPONSES")
    void commandIsConnected(String key, String expectedReply) {
        String reply = composition.getDispatcher().handle(UUID.randomUUID(), key).text();

        Assertions.assertEquals(
                expectedReply,
                reply,
                "Команда не подключена или вернула неожиданный ответ: " + key
        );
    }


    /**
     * Проверка, что вывод команды /help содержит зарегистрированные команды
     */
    @Test
    void helpListsAllCommands() {
        String reply = composition.getDispatcher().handle(UUID.randomUUID(), "/help").text();

        for (String key : COMMANDS) {
            Assertions.assertTrue(reply.contains(key), "В /help нет " + key);
        }
    }

    /**
     * CheckinCommand и диспетчер используют один координатор диалоговых сессий
     */
    @Test
    void checkinCommandAndDispatcherShareSessionCoordinator() {
        UUID user = UUID.randomUUID();
        composition.getDispatcher().handle(user, "/checkin");

        String reply = composition.getDispatcher().handle(user, "7").text();

        Assertions.assertEquals(
                """
                        Выберите сферу из предложенных:
                        Дела, Общение, Здоровье, Отдых
                        """,
                reply
        );
    }


    /**
     * Чекин попадает в историю
     */
    @Test
    void checkinShowsUpInHistory() {
        UUID user = UUID.randomUUID();
        CommandDispatcher dispatcher = composition.getDispatcher();

        Assertions.assertEquals(
                "История пуста. Попробуйте использовать команду /checkin",
                dispatcher.handle(user, "/history").text()
        );

        dispatcher.handle(user, "/checkin");
        dispatcher.handle(user, "7");
        dispatcher.handle(user, "Дела");
        dispatcher.handle(user, "много тикетов");
        dispatcher.handle(user, "/approve");

        String history = dispatcher.handle(user, "/history").text();
        String expectedHistory = " \uD83D\uDCC5 Ваша история записей:\n"
                + "01.01.2026\n"
                + "15:00 - 7/10 - Дела\n"
                + "Заметка: много тикетов";
        Assertions.assertEquals(expectedHistory, history);
    }
}