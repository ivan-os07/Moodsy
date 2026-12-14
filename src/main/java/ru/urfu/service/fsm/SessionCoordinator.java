package ru.urfu.service.fsm;

import ru.urfu.application.BotResponse;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Координатор FSM.
 * Не знает о конкретных сценариях и шагах: находит входное состояние по типу диалога
 * или текущее состояние пользователя и делегирует ему обработку через {@link DialogState}.
 * Переходы между состояниями и закрытие диалога выполняют сами состояния
 * (кроме глобальной отмены {@code /exit}).
 */
public class SessionCoordinator {

    /**
     * Команда глобальной отмены диалога.
     */
    private static final String CMD_EXIT = "/exit";

    /**
     * Текст отсутствия активного диалога.
     */
    private static final String NO_SESSION = "Активного диалога нет.";

    /**
     * Текст отмены диалога.
     */
    private static final String CANCELLED = "Диалог отменён.";

    /**
     * Хранилище текущих состояний диалогов.
     */
    private final SessionStore sessionStore;

    /**
     * Входные состояния сценариев, поиск по типу диалога.
     */
    private final Map<DialogType, DialogState> entryStates;

    /**
     * Создаёт координатор диалогов.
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
     * Запускает диалог указанного типа: делегирует входному состоянию сценария
     * тот же вызов {@link DialogState#handle(UUID, String)}, что и на любом другом шаге.
     * Сохранение (в том числе перезапись прошлой сессии) выполняет само состояние.
     *
     * @param userId     идентификатор пользователя
     * @param dialogType тип запускаемого диалога
     * @return ответ первого шага диалога
     * @throws NullPointerException  если {@code userId} или {@code dialogType} равны {@code null}
     * @throws IllegalStateException если для типа диалога не зарегистрировано входное состояние
     */
    public BotResponse start(UUID userId, DialogType dialogType) {
        Objects.requireNonNull(userId, "userId не может быть null");
        Objects.requireNonNull(dialogType, "dialogType не может быть null");
        DialogState entryState = entryStates.get(dialogType);
        if (entryState == null) {
            throw new IllegalStateException("Не зарегистрировано входное состояние для диалога: " + dialogType);
        }
        return entryState.handle(userId, "");
    }

    /**
     * Обрабатывает ввод пользователя в рамках его активного диалога.
     *
     * @param userId идентификатор пользователя
     * @param text   текст сообщения или значение нажатой кнопки
     * @return ответ текущего состояния либо сообщение об отсутствии диалога
     * @throws NullPointerException если {@code userId} равен {@code null}
     */
    public BotResponse handle(UUID userId, String text) {
        Objects.requireNonNull(userId, "userId не может быть null");
        DialogState currentState = sessionStore.findById(userId).orElse(null);
        if (currentState == null) {
            return new BotResponse(NO_SESSION);
        }
        String normalizedText = text == null ? "" : text.trim();
        if (CMD_EXIT.equalsIgnoreCase(normalizedText)) {
            sessionStore.remove(userId);
            return new BotResponse(CANCELLED);
        }
        return currentState.handle(userId, normalizedText);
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