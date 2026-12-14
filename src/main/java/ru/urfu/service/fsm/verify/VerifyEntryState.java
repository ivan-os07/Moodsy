package ru.urfu.service.fsm.verify;

import ru.urfu.application.BotResponse;
import ru.urfu.service.fsm.DialogState;
import ru.urfu.service.fsm.SessionStore;
import ru.urfu.service.link.LinkService;

import java.util.Objects;
import java.util.UUID;

/**
 * Входное состояние сценария {@code /verify}.
 * Переводит пользователя на шаг ввода кода и запрашивает одноразовый код.
 */
public class VerifyEntryState implements DialogState {

    /**
     * Сообщение с запросом одноразового кода подключения.
     */
    private static final String CODE_WAIT = "Для привязки новой платформы введите код";

    /**
     * Хранилище состояний диалогов.
     */
    private final SessionStore sessionStore;

    /**
     * Сервис проверки одноразовых кодов и привязки платформ.
     */
    private final LinkService linkService;

    /**
     * Фабрика клавиатур диалога привязки платформы.
     */
    private final VerifyKeyboardFactory keyboardFactory;

    /**
     * Создаёт входное состояние сценария привязки платформы.
     *
     * @param sessionStore    хранилище состояний диалогов
     * @param linkService     сервис проверки кодов и привязки
     * @param keyboardFactory фабрика клавиатур для диалога
     * @throws NullPointerException если любой из аргументов равен {@code null}
     */
    public VerifyEntryState(
            SessionStore sessionStore,
            LinkService linkService,
            VerifyKeyboardFactory keyboardFactory
    ) {
        this.sessionStore = Objects.requireNonNull(sessionStore, "sessionStore не может быть null");
        this.linkService = Objects.requireNonNull(linkService, "linkService не может быть null");
        this.keyboardFactory = Objects.requireNonNull(keyboardFactory, "keyboardFactory не может быть null");
    }

    @Override
    public BotResponse handle(UUID userId, String input) {
        Objects.requireNonNull(userId, "userId не может быть null");
        Objects.requireNonNull(input, "input не может быть null");
        sessionStore.save(userId, new VerifyCodeState(sessionStore, linkService, keyboardFactory));
        return new BotResponse(CODE_WAIT);
    }
}