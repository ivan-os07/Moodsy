package ru.urfu.service.fsm;

import ru.urfu.application.BotResponse;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Координатор FSM.
 * Владеет хранилищем,
 * сам управляет стартом/перезаписью/глобальной отменой,
 * маршрутизирует ввод в нужный сценарий по типу сессии
 */
public class SessionCoordinator {

    /**
     * Команда /exit
     */
    private static final String CMD_EXIT = "/exit";

    /**
     * Текст отсутствия активного диалога
     */
    private static final String NO_SESSION = "Активного диалога нет.";

    /**
     * Текст отмены диалога
     */
    private static final String CANCELLED = "Диалог отменён.";

    /**
     * Хранилище открытых сессий диалогов.
     */
    private final SessionStore sessionStore;
    /**
     * Входные сценарии диалогов, поиск по типу диалога
     *
     */
    private final Map<DialogType, DialogState> entryStates;


    /**
     * Создаёт сервис координатора.
     *
     * @param sessionStore хранилище активных состояний
     * @param entryStates  входные состояния сценариев по типам диалогов
     * @throws NullPointerException если любой из аргументов равен {@code null}
     */
    public SessionCoordinator(
            SessionStore sessionStore,
            Map<DialogType, DialogState> entryStates
    ) {
        this.sessionStore = Objects.requireNonNull(sessionStore, "sessionStore не может быть null");
        this.entryStates = Map.copyOf(Objects.requireNonNull(entryStates, "entryStates не может быть null"));
    }

    /**
     * Запускает диалог указанного типа.
     * Если у пользователя уже была открыта другая сессия, она перезаписывается.
     *
     * @param userId     идентификатор пользователя
     * @param dialogType тип запускаемого диалога
     * @return ответ первого шага диалога
     * @throws NullPointerException если {@code userId} или {@code dialogType} равны {@code null}
     */
    public BotResponse start(UUID userId, DialogType dialogType) {
        Objects.requireNonNull(userId, "userId не может быть null");
        Objects.requireNonNull(dialogType, "dialogType не может быть null");
        //TODO
    }


    /**
     * Обрабатывает ввод пользователя в рамках его активной сессии.
     *
     * @param userId идентификатор пользователя
     * @param text   текст сообщения или значение нажатой кнопки
     * @return ответ на текущий шаг диалога
     * @throws NullPointerException  если {@code userId} равен {@code null}
     * @throws IllegalStateException если неподдерживаемый тип сессии
     */
    public BotResponse handle(UUID userId, String text) {
        Objects.requireNonNull(userId, "userId не может быть null");
        //TODO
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
        //TODO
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
