package ru.urfu;

import ru.urfu.commands.*;
import ru.urfu.repository.MoodRepository;
import ru.urfu.repository.UserRepository;
import ru.urfu.service.UserService;
import ru.urfu.service.analytics.MoodAnalyticsService;
import ru.urfu.service.fsm.DialogState;
import ru.urfu.service.fsm.DialogType;
import ru.urfu.service.fsm.InMemorySessionStore;
import ru.urfu.service.fsm.SessionCoordinator;
import ru.urfu.service.fsm.SessionStore;
import ru.urfu.service.fsm.checkin.CheckinEntryState;
import ru.urfu.service.fsm.checkin.CheckinKeyboardFactory;
import ru.urfu.service.fsm.stats.StatsEntryState;
import ru.urfu.service.fsm.stats.StatsFormatter;
import ru.urfu.service.fsm.stats.StatsKeyboard;
import ru.urfu.service.fsm.verify.VerifyEntryState;
import ru.urfu.service.fsm.verify.VerifyKeyboardFactory;
import ru.urfu.service.link.AccountMerger;
import ru.urfu.service.link.InMemoryLinkCodeStore;
import ru.urfu.service.link.LinkCodeStore;
import ru.urfu.service.link.LinkService;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Objects;

/**
 * Composition root: связывает сервисы, диалоговые сценарии и команды.
 * Конкретные реализации хранилищ передаются снаружи, поэтому класс
 * не зависит от Telegram и SQLite и может собираться в тестах на
 * in-memory зависимостях.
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
     * @param clock          источник времени
     * @param moodRepository репозиторий записей настроения
     * @param userRepository репозиторий пользователей
     * @param accountMerger  компонент слияния аккаунтов
     * @throws NullPointerException если любой аргумент равен {@code null}
     */
    public BotComposition(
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
                getSessionCoordinator(moodRepository, moscowClock, linkService);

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
    private SessionCoordinator getSessionCoordinator(
            MoodRepository moodRepository,
            Clock moscowClock,
            LinkService linkService
    ) {
        MoodAnalyticsService analyticsService = new MoodAnalyticsService();

        //FSM: единое хранилище, входные состояния сценариев и координатор
        SessionStore sessionStore = new InMemorySessionStore();

        Map<DialogType, DialogState> entryStates = Map.of(
                DialogType.CHECKIN, new CheckinEntryState(
                        sessionStore,
                        moodRepository,
                        moscowClock,
                        new CheckinKeyboardFactory()
                ),
                DialogType.STATS, new StatsEntryState(
                        sessionStore,
                        moodRepository,
                        analyticsService,
                        moscowClock,
                        new StatsFormatter(),
                        new StatsKeyboard()
                ),
                DialogType.VERIFY, new VerifyEntryState(
                        sessionStore,
                        linkService,
                        new VerifyKeyboardFactory()
                )
        );

        return new SessionCoordinator(sessionStore, entryStates);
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