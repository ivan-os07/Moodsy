package ru.urfu;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import ru.urfu.model.PlatformIdentity;
import ru.urfu.model.PlatformType;
import ru.urfu.repository.sqlite.Database;
import ru.urfu.repository.sqlite.SqliteAccountMerger;
import ru.urfu.repository.sqlite.SqliteMoodRepository;
import ru.urfu.repository.sqlite.SqliteUserRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

/**
 * Интеграционные тесты {@link MoodsyBot}: проверяют работу точки входа бота
 * вместе с командами, FSM и SQLite-хранилищем без транспортного слоя.
 */
class MoodsyBotTest {

    /**
     * Сообщение о неизвестной команде.
     */
    private static final String UNKNOWN = "Неизвестная команда";

    /**
     * Префикс сообщения с кодом привязки платформы.
     */
    private static final String CODE_PREFIX =
            "Ваш код для подключения платформы: ";

    /**
     * Зарегистрированные команды.
     * Static необходим для FieldSource (этот метод принимает только static).
     */
    private static final List<String> COMMANDS = List.of(
            "/start",
            "/help",
            "/checkin",
            "/history",
            "/stats",
            "/link",
            "/verify"
    );

    /**
     * База данных в оперативной памяти.
     */
    private Database database;

    /**
     * Счётчик для уникальных платформенных идентичностей.
     */
    private int userCounter;

    /**
     * Тестируемый экземпляр ядра бота.
     */
    private MoodsyBot bot;

    /**
     * Инициализирует базу данных в памяти и собирает ядро бота перед каждым тестом.
     */
    @BeforeEach
    void setUp() {
        database = new Database();

        bot = new MoodsyBot(
                Clock.fixed(
                        Instant.parse("2026-01-01T12:00:00Z"),
                        ZoneOffset.UTC
                ),
                new SqliteMoodRepository(database),
                new SqliteUserRepository(database),
                new SqliteAccountMerger(database)
        );
    }

    /**
     * Закрывает базу данных после каждого теста.
     */
    @AfterEach
    void tearDown() {
        database.close();
    }

    /**
     * Создаёт уникальный идентификатор пользователя на указанной платформе.
     *
     * @param type тип платформы
     * @return идентификатор платформенного аккаунта
     */
    private PlatformIdentity newIdentity(PlatformType type) {
        return new PlatformIdentity(type, "test-" + (++userCounter));
    }

    /**
     * Проверяет, что все команды подключены.
     *
     * @param key команда
     */
    @ParameterizedTest
    @FieldSource("COMMANDS")
    void commandIsConnected(String key) {
        String reply = bot.handle(newIdentity(PlatformType.TELEGRAM), key).text();

        Assertions.assertFalse(
                reply.contains(UNKNOWN),
                "Команда не подключена: " + key
        );
    }

    /**
     * Проверяет, что вывод команды /help содержит все зарегистрированные команды.
     */
    @Test
    void helpListsAllCommands() {
        String reply = bot.handle(newIdentity(PlatformType.TELEGRAM), "/help").text();

        for (String key : COMMANDS) {
            Assertions.assertTrue(reply.contains(key), "В /help нет " + key);
        }
    }

    /**
     * Проверяет, что CheckinCommand и диспетчер используют общий координатор диалоговых сессий.
     */
    @Test
    void checkinCommandAndDispatcherShareSessionCoordinator() {
        PlatformIdentity user = newIdentity(PlatformType.TELEGRAM);
        bot.handle(user, "/checkin");

        String reply = bot.handle(user, "7").text();

        Assertions.assertFalse(reply.contains(UNKNOWN), "Диспетчер не видит сессию чекина");
    }

    /**
     * Проверяет, что сохранённый чекин отображается в истории пользователя.
     */
    @Test
    void checkinShowsUpInHistory() {
        PlatformIdentity user = newIdentity(PlatformType.TELEGRAM);

        Assertions.assertTrue(bot
                .handle(user, "/history")
                .text()
                .contains("История пуста")
        );

        bot.handle(user, "/checkin");
        bot.handle(user, "7");
        bot.handle(user, "Дела");
        bot.handle(user, "много тикетов");
        bot.handle(user, "/approve");

        String history = bot.handle(user, "/history").text();
        Assertions.assertTrue(history.contains("7/10"));
    }

    /**
     * Проверяет, что после привязки Discord к Telegram по коду из /link
     * история чекинов становится общей на обеих платформах.
     */
    @Test
    void linkCodeIsAcceptedByVerifyAndSharesHistoryAcrossPlatforms() {
        PlatformIdentity telegramUser = newIdentity(PlatformType.TELEGRAM);
        PlatformIdentity discordUser = newIdentity(PlatformType.DISCORD);

        bot.handle(telegramUser, "/checkin");
        bot.handle(telegramUser, "7");
        bot.handle(telegramUser, "Дела");
        bot.handle(telegramUser, "много тикетов");
        bot.handle(telegramUser, "/approve");

        String linkText = bot.handle(telegramUser, "/link").text();

        Assertions.assertTrue(
                linkText.startsWith(CODE_PREFIX),
                "Команда /link вернула неожиданный ответ: " + linkText
        );
        String code = linkText.substring(CODE_PREFIX.length());

        bot.handle(discordUser, "/verify");
        String reply = bot.handle(discordUser, code).text();

        Assertions.assertEquals("Платформа успешно привязана", reply);

        String discordHistory = bot.handle(discordUser, "/history").text();
        Assertions.assertTrue(discordHistory.contains("7/10"));
        Assertions.assertTrue(discordHistory.contains("много тикетов"));
    }

    /**
     * Проверяет, что {@link MoodsyBot#handle(PlatformIdentity, String)}
     * отклоняет {@code null} вместо идентификатора платформы.
     */
    @Test
    void handleRejectsNullIdentity() {
        NullPointerException exception = Assertions.assertThrows(
                NullPointerException.class,
                () -> bot.handle(null, "/start")
        );

        Assertions.assertEquals("identity не может быть null", exception.getMessage());
    }
}
