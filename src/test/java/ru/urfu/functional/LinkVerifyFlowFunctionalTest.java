package ru.urfu.functional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.urfu.application.BotResponse;
import ru.urfu.commands.CommandDispatcher;
import ru.urfu.commands.CommandRegistry;
import ru.urfu.commands.LinkCommand;
import ru.urfu.commands.VerifyCommand;
import ru.urfu.model.PlatformIdentity;
import ru.urfu.model.PlatformType;
import ru.urfu.model.User;
import ru.urfu.repository.inmemory.InMemoryMoodRepository;
import ru.urfu.repository.sqlite.Database;
import ru.urfu.repository.sqlite.SqliteUserRepository;
import ru.urfu.service.analytics.MoodAnalyticsService;
import ru.urfu.service.fsm.InMemorySessionStore;
import ru.urfu.service.fsm.SessionCoordinator;
import ru.urfu.service.fsm.checkin.CheckinFsmHandler;
import ru.urfu.service.fsm.checkin.CheckinKeyboardFactory;
import ru.urfu.service.fsm.stats.StatsFormatter;
import ru.urfu.service.fsm.stats.StatsFsmHandler;
import ru.urfu.service.fsm.stats.StatsKeyboard;
import ru.urfu.service.fsm.verify.VerifyFsmHandler;
import ru.urfu.service.fsm.verify.VerifyKeyboardFactory;
import ru.urfu.service.link.LinkCodeStore;
import ru.urfu.service.link.LinkService;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.UUID;

/**
 * Функциональный тест полного сценария привязки новой платформы.
 * Тест собирает реальную композицию бота без транспортного слоя:
 * диспетчер, FSM, SQLite в памяти и реальное слияние аккаунтов.
 */
class LinkVerifyFlowFunctionalTest {

    /**
     * Префикс сообщения с кодом привязки.
     */
    private static final String CODE_PREFIX =
            "Ваш код для подключения платформы: ";

    /**
     * Сообщение об успешной привязке.
     */
    private static final String SUCCESS_MESSAGE =
            "Платформа успешно привязана";

    /**
     * Сообщение о неверном коде.
     */
    private static final String CODE_ERROR =
            "Ошибка неверный код";

    /**
     * Изолированная база данных в памяти.
     */
    private Database database;

    /**
     * Репозиторий пользователей поверх SQLite.
     */
    private SqliteUserRepository userRepository;

    /**
     * Диспетчер: принимает текст пользователя, как это делает транспорт.
     */
    private CommandDispatcher dispatcher;

    /**
     * Внутренний идентификатор владельца кода.
     */
    private UUID ownerId;

    /**
     * Внутренний идентификатор пользователя, привязывающего платформу.
     */
    private UUID joiningId;

    /**
     * Собирает бота целиком на реальном SQLite в памяти.
     */
    @BeforeEach
    void setUp() {
        database = new Database();
        userRepository = new SqliteUserRepository(database);
        ownerId = userRepository.getOrCreate(
                new PlatformIdentity(PlatformType.TELEGRAM, "owner-telegram")
        ).getId();
        joiningId = userRepository.getOrCreate(
                new PlatformIdentity(PlatformType.DISCORD, "joining-discord")
        ).getId();

        Clock clock = Clock.fixed(
                Instant.parse("2026-11-02T12:00:00Z"),
                ZoneOffset.UTC
        );
        InMemoryMoodRepository moodRepository = new InMemoryMoodRepository();
        CheckinFsmHandler checkinFsm = new CheckinFsmHandler(
                moodRepository,
                clock,
                new CheckinKeyboardFactory()
        );
        StatsFsmHandler statsFsm = new StatsFsmHandler(
                moodRepository,
                new MoodAnalyticsService(),
                clock,
                new StatsFormatter(),
                new StatsKeyboard()
        );
        LinkService linkService = new LinkService(
                new LinkCodeStore(),
                userRepository
        );
        VerifyFsmHandler verifyFsm = new VerifyFsmHandler(
                linkService,
                new VerifyKeyboardFactory()
        );
        SessionCoordinator sessionCoordinator = new SessionCoordinator(
                new InMemorySessionStore(),
                checkinFsm,
                statsFsm,
                verifyFsm
        );
        CommandRegistry registry = new CommandRegistry();
        registry.register(new LinkCommand(linkService));
        registry.register(new VerifyCommand(sessionCoordinator));
        dispatcher = new CommandDispatcher(registry, sessionCoordinator);
    }

    /**
     * Закрывает базу данных после каждого теста.
     */
    @AfterEach
    void tearDown() {
        database.close();
    }

    /**
     * Извлекает код привязки из ответа команды /link.
     *
     * @param text ответ команды
     * @return одноразовый код
     */
    private UUID extractCode(String text) {
        Assertions.assertTrue(
                text.startsWith(CODE_PREFIX),
                "Команда /link вернула неожиданный ответ: " + text
        );
        return UUID.fromString(text.substring(CODE_PREFIX.length()));
    }

    /**
     * Проверяет полный успешный сценарий:
     * владелец получает код, второй пользователь вводит его в /verify,
     * после чего аккаунты объединяются.
     */
    /**
     * Тестируем успешную привязку новой платформы через код подтверждения.
     */
    @Test
    void testSuccessfulLinkAndVerifyMergesAccounts() {
        BotResponse linkResponse = dispatcher.handle(ownerId, "/link");
        UUID code = extractCode(linkResponse.text());

        BotResponse verifyStart = dispatcher.handle(joiningId, "/verify");
        BotResponse success = dispatcher.handle(joiningId, code.toString());

        Assertions.assertEquals(
                "Для привязки новой платформы введите код",
                verifyStart.text()
        );
        Assertions.assertEquals(SUCCESS_MESSAGE, success.text());

        User owner = userRepository.findByPlatformIdentity(
                new PlatformIdentity(PlatformType.TELEGRAM, "owner-telegram")
        ).orElseThrow();

        User linkedUser = userRepository.findByPlatformIdentity(
                new PlatformIdentity(PlatformType.DISCORD, "joining-discord")
        ).orElseThrow();

        Assertions.assertEquals(ownerId, owner.getId());
        Assertions.assertEquals(ownerId, linkedUser.getId());

        Assertions.assertEquals(2, owner.getPlatforms().size());
        Assertions.assertTrue(owner.getPlatforms().contains(
                new PlatformIdentity(PlatformType.TELEGRAM, "owner-telegram")
        ));
        Assertions.assertTrue(owner.getPlatforms().contains(
                new PlatformIdentity(PlatformType.DISCORD, "joining-discord")
        ));

        // Исходная запись пользователя сохраняется в БД.

    }

    /**
     * Проверяет, что неверный код оставляет пользователя в диалоге,
     * а кнопка выхода завершает его.
     */
    @Test
    void testVerifyWithUnknownCodeKeepsDialogUntilExit() {
        dispatcher.handle(joiningId, "/verify");

        BotResponse invalid = dispatcher.handle(joiningId, "не-код");

        Assertions.assertEquals(CODE_ERROR, invalid.text());
        Assertions.assertNotNull(invalid.keyboard());

        BotResponse exit = dispatcher.handle(joiningId, "/exit_verify");

        Assertions.assertEquals(
                "Вы вышли из режима добавления платформы",
                exit.text()
        );
        Assertions.assertTrue(userExists(joiningId));
    }

    /**
     * Проверяет, что владелец кода не может привязать аккаунт к самому себе.
     */
    @Test
    void testSelfLinkIsRejected() {
        BotResponse linkResponse = dispatcher.handle(ownerId, "/link");
        UUID code = extractCode(linkResponse.text());
        dispatcher.handle(ownerId, "/verify");

        BotResponse response = dispatcher.handle(ownerId, code.toString());

        Assertions.assertEquals(
                "Ошибка: нельзя привязать аккаунт к самому себе",
                response.text()
        );
        Assertions.assertTrue(userExists(ownerId));
        Assertions.assertTrue(userExists(joiningId));
    }

    /**
     * Проверяет, что два пользователя могут параллельно получать коды
     * и привязывать платформы, не влияя на чужие коды.
     */
    @Test
    void testTwoUsersCanLinkInParallel() {
        UUID secondOwnerId = userRepository.getOrCreate(
                new PlatformIdentity(PlatformType.TELEGRAM, "owner-telegram-2")
        ).getId();
        UUID secondJoiningId = userRepository.getOrCreate(
                new PlatformIdentity(PlatformType.DISCORD, "joining-discord-2")
        ).getId();
        UUID firstCode = extractCode(
                dispatcher.handle(ownerId, "/link").text()
        );
        UUID secondCode = extractCode(
                dispatcher.handle(secondOwnerId, "/link").text()
        );

        dispatcher.handle(joiningId, "/verify");
        dispatcher.handle(secondJoiningId, "/verify");
        BotResponse firstSuccess = dispatcher.handle(
                joiningId,
                firstCode.toString()
        );
        BotResponse secondSuccess = dispatcher.handle(
                secondJoiningId,
                secondCode.toString()
        );

        Assertions.assertEquals(SUCCESS_MESSAGE, firstSuccess.text());
        Assertions.assertEquals(SUCCESS_MESSAGE, secondSuccess.text());
        Assertions.assertTrue(userExists(joiningId));
        Assertions.assertTrue(userExists(secondJoiningId));
        User firstOwner = userRepository.findByPlatformIdentity(
                new PlatformIdentity(PlatformType.TELEGRAM, "owner-telegram")
        ).orElseThrow();

        User secondOwner = userRepository.findByPlatformIdentity(
                new PlatformIdentity(PlatformType.TELEGRAM, "owner-telegram-2")
        ).orElseThrow();

        Assertions.assertTrue(firstOwner.getPlatforms().contains(
                new PlatformIdentity(PlatformType.DISCORD, "joining-discord")
        ));

        Assertions.assertTrue(secondOwner.getPlatforms().contains(
                new PlatformIdentity(PlatformType.DISCORD, "joining-discord-2")
        ));
    }

    /**
     * Проверяет, существует ли пользователь с указанным
     * внутренним идентификатором
     *
     * @param userId внутренний идентификатор пользователя
     * @return true, если существует
     */
     boolean userExists(UUID userId) {
        Objects.requireNonNull(userId, "userId не может быть null");

        return database.read(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT 1 FROM users WHERE id = ?"
            )) {
                statement.setString(1, userId.toString());

                try (ResultSet resultSet = statement.executeQuery()) {
                    return resultSet.next();
                }
            }
        });
    }
}
