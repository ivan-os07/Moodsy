package ru.urfu;

import ru.urfu.application.BotResponse;
import ru.urfu.commands.*;
import ru.urfu.model.PlatformIdentity;
import ru.urfu.repository.MoodRepository;
import ru.urfu.repository.UserRepository;
import ru.urfu.service.UserService;
import ru.urfu.service.fsm.InMemorySessionStore;
import ru.urfu.service.fsm.SessionCoordinator;
import ru.urfu.service.link.AccountMerger;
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

        LinkCodeStore linkCodeStore = new LinkCodeStore();
        LinkService linkService = new LinkService(linkCodeStore, accountMerger);

        // FSM: координатор сам собирает входные состояния сценариев
        SessionCoordinator sessionCoordinator = new SessionCoordinator(
                new InMemorySessionStore(),
                moodRepository,
                moscowClock,
                linkService
        );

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