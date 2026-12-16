package ru.urfu.service.fsm;

import ru.urfu.application.BotResponse;
import ru.urfu.repository.MoodRepository;
import ru.urfu.service.analytics.MoodAnalyticsService;
import ru.urfu.service.fsm.checkin.CheckinEntryState;
import ru.urfu.service.fsm.checkin.CheckinKeyboardFactory;
import ru.urfu.service.fsm.stats.StatsEntryState;
import ru.urfu.service.fsm.stats.StatsFormatter;
import ru.urfu.service.fsm.stats.StatsKeyboard;
import ru.urfu.service.fsm.verify.VerifyEntryState;
import ru.urfu.service.fsm.verify.VerifyKeyboardFactory;
import ru.urfu.service.link.LinkService;

import java.time.Clock;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Координатор FSM.
 * Собирает входные состояния сценариев, находит нужное по типу диалога
 * или берёт текущее состояние пользователя и делегирует ему обработку через {@link DialogState}.
 * Переходы между состояниями и закрытие диалога выполняют сами состояния
 * (а принудительное закрытие доступно через {@link #cancel(UUID)}).
 */
public class SessionService {

    /**
     * Хранилище текущих состояний диалогов.
     */
    private final SessionStore sessionStore;

    /**
     * Входные состояния сценариев, поиск по типу диалога.
     * Инвариант: каждому значению {@link DialogType} должно соответствовать
     * зарегистрированное входное состояние. Синхронность enum и этой карты
     * поддерживается вручную в конструкторе — при добавлении нового типа
     * диалога нужно не забыть добавить его состояние сюда.
     */
    private final Map<DialogType, DialogState> entryStates;

    /**
     * Создаёт координатор диалогов и входные состояния всех сценариев.
     *
     * @param sessionStore   хранилище активных состояний
     * @param moodRepository репозиторий записей настроения
     * @param clock          источник времени
     * @param linkService    сервис привязки новой платформы
     * @throws NullPointerException если любой из аргументов равен {@code null}
     */
    public SessionService(
            SessionStore sessionStore,
            MoodRepository moodRepository,
            Clock clock,
            LinkService linkService
    ) {
        this.sessionStore = Objects.requireNonNull(sessionStore, "sessionStore не может быть null");
        Objects.requireNonNull(moodRepository, "moodRepository не может быть null");
        Objects.requireNonNull(clock, "clock не может быть null");
        Objects.requireNonNull(linkService, "linkService не может быть null");

        MoodAnalyticsService analyticsService = new MoodAnalyticsService();
        /* см замечание про инвариантность
        (очевидно, что без DialogType.NAME мы не зарегистрируем команду)*/
        this.entryStates = Map.of(
                DialogType.CHECKIN, new CheckinEntryState(
                        sessionStore,
                        moodRepository,
                        clock,
                        new CheckinKeyboardFactory()
                ),
                DialogType.STATS, new StatsEntryState(
                        sessionStore,
                        moodRepository,
                        analyticsService,
                        clock,
                        new StatsFormatter(),
                        new StatsKeyboard()
                ),
                DialogType.VERIFY, new VerifyEntryState(
                        sessionStore,
                        linkService,
                        new VerifyKeyboardFactory()
                )
        );
    }

    /**
     * Запускает новый диалог указанного типа
     *
     * @param userId     идентификатор пользователя
     * @param text       текст сообщения или значение нажатой кнопки
     * @param dialogType тип запускаемого диалога
     * @return ответ входного состояния диалога
     * @throws NullPointerException  если {@code userId} или {@code dialogType} равны {@code null}
     * @throws IllegalStateException если для типа диалога не зарегистрировано входное состояние
     */
    public BotResponse handle(UUID userId, String text, DialogType dialogType) {
        Objects.requireNonNull(userId, "userId не может быть null");
        Objects.requireNonNull(dialogType, "dialogType не может быть null");

        DialogState state = entryStates.get(dialogType);

        return state.handle(userId, normalize(text));
    }

    /**
     * Продолжает активный диалог пользователя
     *
     * @param userId идентификатор пользователя
     * @param text   текст сообщения или значение нажатой кнопки
     * @return ответ текущего состояния диалога
     * @throws NullPointerException  если {@code userId} равен {@code null}
     * @throws IllegalStateException если активный диалог не найден
     */
    public BotResponse handle(UUID userId, String text) {
        Objects.requireNonNull(userId, "userId не может быть null");

        DialogState state = sessionStore.findById(userId)
                .orElseThrow(() -> new IllegalStateException(
                        "Активный диалог не найден для пользователя: " + userId
                ));

        return state.handle(userId, normalize(text));
    }

    /**
     * Приводит входной текст к виду, с которым работают состояния.
     *
     * @param text исходный текст, может быть {@code null}
     * @return текст без пробелов по краям либо пустая строка
     */
    private static String normalize(String text) {
        return Optional.ofNullable(text).map(String::trim).orElse("");
    }

    /**
     * Проверяет наличие активной сессии у пользователя.
     *
     * @param userId идентификатор пользователя
     * @return {@code true}, если у пользователя открыт любой диалог
     * @throws NullPointerException если {@code userId} равен {@code null}
     */
    public boolean hasActiveSession(UUID userId) {
        Objects.requireNonNull(userId, "userId не может быть null");
        return sessionStore.hasSession(userId);
    }

    /**
     * Принудительно закрывает активную сессию пользователя, если она есть.
     *
     * @param userId идентификатор пользователя
     * @throws NullPointerException если {@code userId} равен {@code null}
     */
    public void cancel(UUID userId) {
        Objects.requireNonNull(userId, "userId не может быть null");
        sessionStore.remove(userId);
    }
}