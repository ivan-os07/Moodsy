package ru.urfu.service.fsm.verify;

import ru.urfu.application.BotResponse;
import ru.urfu.service.fsm.DialogState;
import ru.urfu.service.fsm.SessionStore;
import ru.urfu.service.link.LinkResult;
import ru.urfu.service.link.LinkService;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

/**
 * Состояние ожидания одноразового кода привязки платформы.
 * При успехе или выходе завершает диалог, при ошибке остаётся в этом же состоянии.
 */
public class VerifyCodeState implements DialogState {

    /**
     * Сообщение об успешной привязке платформы.
     */
    private static final String SUCCESS_MESSAGE = "Платформа успешно привязана";

    /**
     * Сообщение об ошибке при вводе неизвестного кода.
     */
    private static final String CODE_ERROR = "Ошибка неверный код";

    /**
     * Сообщение об ошибке при попытке привязать аккаунт к самому себе.
     */
    private static final String SELF_LINK_ERROR = "Ошибка: нельзя привязать аккаунт к самому себе";

    /**
     * Сообщение о конфликте платформенных аккаунтов.
     */
    private static final String CONFLICT_ERROR = "Ошибка: эта платформа уже привязана к аккаунту";

    /**
     * Сообщение о выходе пользователя из диалога.
     */
    private static final String EXITED_MESSAGE = "Вы вышли из режима добавления платформы";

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
     * Обработчики результатов проверки кода: по результату находится действие,
     * возвращающее ответ пользователю (завершающее диалог либо оставляющее его открытым).
     */
    private final Map<LinkResult, Function<UUID, BotResponse>> outcomes = new EnumMap<>(LinkResult.class);

    /**
     * Создаёт состояние ожидания кода привязки.
     *
     * @param sessionStore    хранилище состояний диалогов
     * @param linkService     сервис проверки кодов и привязки
     * @param keyboardFactory фабрика клавиатур для диалога
     * @throws NullPointerException если любой из аргументов равен {@code null}
     */
    public VerifyCodeState(
            SessionStore sessionStore,
            LinkService linkService,
            VerifyKeyboardFactory keyboardFactory
    ) {
        this.sessionStore = Objects.requireNonNull(sessionStore, "sessionStore не может быть null");
        this.linkService = Objects.requireNonNull(linkService, "linkService не может быть null");
        this.keyboardFactory = Objects.requireNonNull(keyboardFactory, "keyboardFactory не может быть null");

        outcomes.put(LinkResult.SUCCESS, this::finishWithSuccess);
        outcomes.put(LinkResult.CODE_NOT_FOUND, userId -> errorResponse(CODE_ERROR));
        outcomes.put(LinkResult.SELF_LINK, userId -> errorResponse(SELF_LINK_ERROR));
        outcomes.put(LinkResult.PLATFORM_CONFLICT, userId -> errorResponse(CONFLICT_ERROR));
    }

    @Override
    public BotResponse handle(UUID userId, String input) {
        Objects.requireNonNull(userId, "userId не может быть null");
        Objects.requireNonNull(input, "input не может быть null");
        String normalized = input.trim();

        if (VerifyKeyboardFactory.EXIT_MODE_ACTION.equalsIgnoreCase(normalized)) {
            sessionStore.remove(userId);
            return new BotResponse(EXITED_MESSAGE);
        }

        LinkResult result = linkService.verifyCode(userId, normalized);
        return outcomes.get(result).apply(userId);
    }

    /**
     * Завершает диалог после успешной привязки платформы.
     *
     * @param userId идентификатор пользователя
     * @return сообщение об успешной привязке
     */
    private BotResponse finishWithSuccess(UUID userId) {
        sessionStore.remove(userId);
        return new BotResponse(SUCCESS_MESSAGE);
    }

    /**
     * Формирует ответ с ошибкой и кнопкой выхода; состояние в хранилище не меняется.
     *
     * @param text текст ошибки
     * @return ответ с текстом ошибки и клавиатурой выхода
     */
    private BotResponse errorResponse(String text) {
        return new BotResponse(text, keyboardFactory.createExitKeyboard());
    }
}