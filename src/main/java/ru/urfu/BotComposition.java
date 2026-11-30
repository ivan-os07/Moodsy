package ru.urfu;

import ru.urfu.commands.*;
import ru.urfu.repository.MoodRepository;
import ru.urfu.repository.UserRepository;
import ru.urfu.repository.sqlite.Database;
import ru.urfu.repository.sqlite.SqliteAccountMerger;
import ru.urfu.repository.sqlite.SqliteMoodRepository;
import ru.urfu.repository.sqlite.SqliteUserRepository;
import ru.urfu.service.UserService;
import ru.urfu.service.analytics.MoodAnalyticsService;
import ru.urfu.service.fsm.FsmService;
import ru.urfu.service.fsm.InMemorySessionStore;
import ru.urfu.service.fsm.SessionCoordinator;
import ru.urfu.service.fsm.SessionStore;
import ru.urfu.service.fsm.checkin.CheckinFsmService;
import ru.urfu.service.fsm.checkin.CheckinKeyboardFactory;
import ru.urfu.service.fsm.checkin.CheckinSession;
import ru.urfu.service.fsm.stats.StatsFormatter;
import ru.urfu.service.fsm.stats.StatsFsmService;
import ru.urfu.service.fsm.stats.StatsKeyboard;
import ru.urfu.service.fsm.stats.StatsSession;
import ru.urfu.service.fsm.verify.VerifyFsmService;
import ru.urfu.service.fsm.verify.VerifyKeyboardFactory;
import ru.urfu.service.fsm.verify.VerifySession;
import ru.urfu.service.link.AccountMerger;
import ru.urfu.service.link.InMemoryLinkCodeStore;
import ru.urfu.service.link.LinkCodeStore;
import ru.urfu.service.link.LinkService;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Objects;

/**
 * Composition root: единственное место, где создаются и связываются
 * компоненты приложения. Не зависит от Telegram, поэтому его можно
 * создавать в тестах.
 */
public class BotComposition {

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
     * @param clock источник времени
     * @throws NullPointerException если {@code clock} равен {@code null}
     */
    public BotComposition(Clock clock, Database database) {
        Clock moscowClock = Objects.requireNonNull(clock, "clock не может быть null")
                .withZone(ZoneOffset.ofHours(3));
        Objects.requireNonNull(database, "database не может быть null");

        // Данные и сервисы
        MoodRepository moodRepository = new SqliteMoodRepository(database);
        UserRepository userRepository = new SqliteUserRepository(database);
        this.userService = new UserService(userRepository);


        LinkCodeStore linkCodeStore = new InMemoryLinkCodeStore();
        AccountMerger accountMerger = new SqliteAccountMerger(database);
        LinkService linkService = new LinkService(linkCodeStore, accountMerger);
        SessionCoordinator sessionCoordinator = getSessionCoordinator(moodRepository,linkService, moscowClock);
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
     * @return координатор диалоговых сессий
     */
    private SessionCoordinator getSessionCoordinator(MoodRepository moodRepository, LinkService linkService, Clock moscowClock) {
        MoodAnalyticsService analyticsService = new MoodAnalyticsService();

        // FSM: единое хранилище, сценарии и координатор
        SessionStore sessionStore = new InMemorySessionStore();
        CheckinKeyboardFactory checkinKeyboardFactory = new CheckinKeyboardFactory();


        FsmService<CheckinSession> checkinFsm = new CheckinFsmService(
                moodRepository,
                moscowClock,
                checkinKeyboardFactory
        );
        FsmService<StatsSession> statsFsm = new StatsFsmService(
                moodRepository,
                analyticsService,
                moscowClock,
                new StatsFormatter(),
                new StatsKeyboard()
        );

        FsmService<VerifySession> verifyFsm = new VerifyFsmService(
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
     * Возвращает диспетчер входящих сообщений.
     *
     * @return диспетчер
     */
    public CommandDispatcher getDispatcher() {
        return dispatcher;
    }

    /**
     * Возвращает сервис пользователей.
     *
     * @return сервис пользователей
     */
    public UserService getUserService() {
        return userService;
    }
}