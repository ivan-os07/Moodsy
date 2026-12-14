package ru.urfu;

import ru.urfu.application.BotResponse;
import ru.urfu.commands.*;
import ru.urfu.model.PlatformIdentity;
import ru.urfu.repository.MoodRepository;
import ru.urfu.repository.UserRepository;
import ru.urfu.service.UserService;
import ru.urfu.service.analytics.MoodAnalyticsService;
import ru.urfu.service.fsm.FsmHandler;
import ru.urfu.service.fsm.InMemorySessionStore;
import ru.urfu.service.fsm.SessionCoordinator;
import ru.urfu.service.fsm.SessionStore;
import ru.urfu.service.fsm.checkin.CheckinFsmHandler;
import ru.urfu.service.fsm.checkin.CheckinKeyboardFactory;
import ru.urfu.service.fsm.checkin.CheckinSession;
import ru.urfu.service.fsm.stats.StatsFormatter;
import ru.urfu.service.fsm.stats.StatsFsmHandler;
import ru.urfu.service.fsm.stats.StatsKeyboard;
import ru.urfu.service.fsm.stats.StatsSession;
import ru.urfu.service.fsm.verify.VerifyFsmHandler;
import ru.urfu.service.fsm.verify.VerifyKeyboardFactory;
import ru.urfu.service.fsm.verify.VerifySession;
import ru.urfu.service.link.AccountMerger;
import ru.urfu.service.link.InMemoryLinkCodeStore;
import ru.urfu.service.link.LinkCodeStore;
import ru.urfu.service.link.LinkService;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.UUID;

/**
 * Единая точка входа ядра бота для транспортного слоя:
 * связывает сервисы, диалоговые сценарии и команды и обрабатывает входящие запросы
 * от пользователей различных платформ.
 * Конкретные реализации хранилищ передаются снаружи, поэтому класс
 * не зависит от Telegram, Discord и SQLite и может собираться в тестах
 * на любых реализациях зависимостей.
 */
public class MoodsyBot {

    /**
     * Диспетчер, который маршрутизирует сообщения по командам.
     */
    private final CommandDispatcher dispatcher;

    /**
     * Сервис пользователей.
     */
    private final UserService userService;

    /**
     * Собирает все компоненты приложения.
     *
     * @param clock          источник времени
     * @param moodRepository репозиторий записей настроения
     * @param userRepository репозиторий пользователей
     * @param accountMerger  компонент слияния аккаунтов
     * @throws NullPointerException если любой аргумент равен {@code null}
     */
    public MoodsyBot(
            Clock clock,
            MoodRepository moodRepository,
            UserRepository userRepository,
            AccountMerger accountMerger
    ) {
        Clock moscowClock = Objects.requireNonNull(clock, "clock не может быть null")
                .withZone(ZoneOffset.ofHours(3));
        Objects.requireNonNull(moodRepository, "moodRepository не может быть null");
        Objects.requireNonNull(userRepository, "userRepository не может быть null");
        Objects.requireNonNull(accountMerger, "accountMerger не может быть null");

        // Данные и сервисы
        this.userService = new UserService(userRepository);

        LinkCodeStore linkCodeStore = new InMemoryLinkCodeStore();
        LinkService linkService = new LinkService(linkCodeStore, accountMerger);

        SessionCoordinator sessionCoordinator =
                createSessionCoordinator(moodRepository, moscowClock, linkService);

        // Команды
        CommandRegistry registry = new CommandRegistry();
        registry.register(new StartCommand());
        registry.register(new HelpCommand(registry));
        registry.register(new CheckinCommand(sessionCoordinator));
        registry.register(new StatsCommand(sessionCoordinator));
        registry.register(new HistoryCommand(moodRepository));

        registry.register(new LinkCommand(linkService));
        registry.register(new VerifyCommand(sessionCoordinator));

        // Диспетчер
        this.dispatcher = new CommandDispatcher(registry, sessionCoordinator);
    }

    /**
     * Создаёт координатор диалоговых сессий с общим хранилищем
     * и сервисами сценариев.
     *
     * @param moodRepository репозиторий записей настроения
     * @param moscowClock    источник времени в московском часовом поясе
     * @param linkService    сервис привязки новой платформы
     * @return координатор диалоговых сессий
     */
    private SessionCoordinator createSessionCoordinator(
            MoodRepository moodRepository,
            Clock moscowClock,
            LinkService linkService
    ) {
        MoodAnalyticsService analyticsService = new MoodAnalyticsService();

        // FSM: единое хранилище, сценарии и координатор
        SessionStore sessionStore = new InMemorySessionStore();
        CheckinKeyboardFactory checkinKeyboardFactory = new CheckinKeyboardFactory();

        FsmHandler<CheckinSession> checkinFsm = new CheckinFsmHandler(
                moodRepository,
                moscowClock,
                checkinKeyboardFactory
        );
        FsmHandler<StatsSession> statsFsm = new StatsFsmHandler(
                moodRepository,
                analyticsService,
                moscowClock,
                new StatsFormatter(),
                new StatsKeyboard()
        );

        FsmHandler<VerifySession> verifyFsm = new VerifyFsmHandler(
                linkService, new VerifyKeyboardFactory()
        );

        return new SessionCoordinator(
                sessionStore,
                checkinFsm,
                statsFsm,
                verifyFsm
        );
    }

    /**
     * Обрабатывает входящее сообщение или нажатие кнопки от пользователя внешней платформы:
     * находит или создаёт внутреннего пользователя и передаёт ввод в диспетчер.
     *
     * @param identity идентификатор аккаунта пользователя на внешней платформе
     * @param text     текст сообщения, команды или действия кнопки
     * @return ответ бота для отправки пользователю
     * @throws NullPointerException если {@code identity} равен {@code null}
     */
    public BotResponse handle(PlatformIdentity identity, String text) {
        Objects.requireNonNull(identity, "identity не может быть null");
        UUID userId = userService.getOrCreateUserId(identity);
        return dispatcher.handle(userId, text);
    }
}
