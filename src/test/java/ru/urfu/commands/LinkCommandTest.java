package ru.urfu.commands;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.urfu.application.BotResponse;
import ru.urfu.service.link.AccountMerger;
import ru.urfu.service.link.InMemoryLinkCodeStore;
import ru.urfu.service.link.LinkService;

import java.util.UUID;

/**
 * Тестирование команды /link.
 */
class LinkCommandTest {

    /**
     * Ожидаемое сообщение при вызове команды с параметрами.
     */
    private static final String ARGS_ERROR =
            "❌ Команда /link вызывается без параметров.";

    /**
     * Идентификатор пользователя, запрашивающего код.
     */
    private UUID userId;

    /**
     * Код, который выдаёт тестовый генератор.
     */
    private UUID code;

    /**
     * Хранилище выданных кодов.
     */
    private InMemoryLinkCodeStore linkCodeStore;

    /**
     * Тестируемая команда.
     */
    private LinkCommand command;

    /**
     * Создаёт команду с детерминированным генератором кодов
     * и хранилищем в памяти.
     */
    @BeforeEach
    void setUp() {
        userId = UUID.fromString("00000000-0000-0000-0000-000000000101");
        code = UUID.fromString("00000000-0000-0000-0000-000000000201");
        linkCodeStore = new InMemoryLinkCodeStore();
        AccountMerger accountMerger = (ownerUserId, joiningUserId) -> true;
        LinkService linkService = new LinkService(linkCodeStore, accountMerger, () -> code);
        command = new LinkCommand(linkService);
    }

    /**
     * Проверяет ключ и описание команды.
     */
    @Test
    void testCommandMetadata() {
        Assertions.assertEquals("/link", command.getCommandKey());
        Assertions.assertEquals(
                "Получить код для подключения новой платформы",
                command.getDescription()
        );
    }

    /**
     * Проверяет, что команда без аргументов выдаёт код
     * и сохраняет его за пользователем.
     */
    @Test
    void testExecuteWithoutArgsGeneratesCode() {
        BotResponse response = command.execute(userId, new String[0]);

        Assertions.assertEquals(
                "Ваш код для подключения платформы: " + code,
                response.text()
        );
        Assertions.assertTrue(response.keyboard().isEmpty());
        Assertions.assertEquals(userId, linkCodeStore.find(code).orElseThrow());
    }

    /**
     * Проверяет, что {@code null} вместо аргументов обрабатывается
     * как вызов без параметров.
     */
    @Test
    void testExecuteWithNullArgsGeneratesCode() {
        BotResponse response = command.execute(userId, null);

        Assertions.assertEquals(
                "Ваш код для подключения платформы: " + code,
                response.text()
        );
        Assertions.assertEquals(userId, linkCodeStore.find(code).orElseThrow());
    }

    /**
     * Проверяет, что вызов с аргументами возвращает ошибку
     * и не создаёт новый код.
     */
    @Test
    void testExecuteWithArgsReturnsErrorAndDoesNotGenerateCode() {
        BotResponse response = command.execute(userId, new String[]{"лишний"});

        Assertions.assertEquals(ARGS_ERROR, response.text());
        Assertions.assertTrue(response.keyboard().isEmpty());
        Assertions.assertTrue(linkCodeStore.find(code).isEmpty());
    }

    /**
     * Проверяет, что конструктор отклоняет {@code null}-сервис.
     */
    @Test
    void testConstructorRejectsNullLinkService() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> new LinkCommand(null)
        );

        Assertions.assertEquals("linkService не может быть null", exception.getMessage());
    }
}
