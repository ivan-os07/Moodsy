package ru.urfu;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import ru.urfu.commands.CommandDispatcher;
import ru.urfu.model.PlatformIdentity;
import ru.urfu.model.PlatformType;
import ru.urfu.repository.inmemory.InMemoryMoodRepository;
import ru.urfu.repository.inmemory.InMemoryUserRepository;
import ru.urfu.repository.sqlite.Database;
import ru.urfu.repository.sqlite.SqliteAccountMerger;
import ru.urfu.repository.sqlite.SqliteMoodRepository;
import ru.urfu.repository.sqlite.SqliteUserRepository;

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
     * Сообщение о неизвестной команде.
     */
    private final String UNKNOWN = "Неизвестная команда";

    /**
     * Префикс сообщения с кодом привязки платформы.
     */
    private static final String CODE_PREFIX =
            "Ваш код для подключения платформы: ";

    /**
     * Зарегистрированные команды
     * Static необходим для FieldSource (этот метод принимает только static)
     */
    private final static List<String> COMMANDS = List.of(
            "/start",
            "/help",
            "/checkin",
            "/history",
            "/stats",
            "/link",
            "/verify"
    );

    /**
     * Композитор на in-memory зависимостях.
     */
    private BotComposition composition = new BotComposition(
            Clock.fixed(Instant.parse("2026-01-01T12:00:00Z"),
                    ZoneOffset.UTC
            ),
            new InMemoryMoodRepository(),
            new InMemoryUserRepository(),
            (ownerUserId, joiningUserId) -> true
    );
    /**
     * База данных в оперативной памяти
     */
    private Database database;
    /**
     * Счетчик для уникальных платформенных идентичностей
     */
    private int userCounter;
    /**
     * Композитор
     */
    private BotComposition botComposition;

    @BeforeEach
    void setUp() {
        database = new Database();

        composition = new BotComposition(
                Clock.fixed(
                        Instant.parse("2026-01-01T12:00:00Z"),
                        ZoneOffset.UTC
                ),
                new SqliteMoodRepository(database),
                new SqliteUserRepository(database),
                new SqliteAccountMerger(database)
        );
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    /**
     * Создаёт пользователя в базе: записи настроения привязаны к существующему пользователю
     *
     * @return внутренний идентификатор пользователя
     */
    private UUID newUser(PlatformType type) {
        return composition.getUserService().getOrCreateUserId(
                new PlatformIdentity(type, "test-" + (++userCounter)));
    }

    /**
     * Проверка, что все команды подключены
     *
     * @param key команда
     */
    @ParameterizedTest
    @FieldSource("COMMANDS")
    void commandIsConnected(String key) {
        String reply = composition.getDispatcher().handle(UUID.randomUUID(), key).text();

        Assertions.assertFalse(
                reply.contains(UNKNOWN),
                "Команда не подключена: " + key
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
        UUID user = newUser(PlatformType.TELEGRAM);
        composition.getDispatcher().handle(user, "/checkin");

        String reply = composition.getDispatcher().handle(user, "7").text();

        Assertions.assertFalse(reply.contains(UNKNOWN), "Диспетчер не видит сессию чекина");
    }


    /**
     * Чекин попадает в историю
     */
    @Test
    void checkinShowsUpInHistory() {
        UUID user = newUser(PlatformType.TELEGRAM);
        CommandDispatcher dispatcher = composition.getDispatcher();

        Assertions.assertTrue(dispatcher
                .handle(user, "/history")
                .text()
                .contains("История пуста")
        );

        dispatcher.handle(user, "/checkin");
        dispatcher.handle(user, "7");
        dispatcher.handle(user, "Дела");
        dispatcher.handle(user, "много тикетов");
        dispatcher.handle(user, "/approve");

        String history = dispatcher.handle(user, "/history").text();
        Assertions.assertTrue(history.contains("7/10"));
    }

    /**
     * Проверяет, что код из /link принимается диалогом /verify
     * через собранную композицию.
     */
    @Test
    void linkCodeIsAcceptedByVerifyThroughComposition() {
        UUID ownerId = newUser(PlatformType.TELEGRAM);
        UUID joiningId = newUser(PlatformType.DISCORD);

        String linkText = composition.getDispatcher().handle(ownerId, "/link").text();

        Assertions.assertTrue(
                linkText.startsWith(CODE_PREFIX),
                "Команда /link вернула неожиданный ответ: " + linkText
        );
        String code = linkText.substring(CODE_PREFIX.length());

        composition.getDispatcher().handle(joiningId, "/verify");
        String reply = composition.getDispatcher().handle(joiningId, code).text();

        Assertions.assertEquals("Платформа успешно привязана", reply);
    }
}
