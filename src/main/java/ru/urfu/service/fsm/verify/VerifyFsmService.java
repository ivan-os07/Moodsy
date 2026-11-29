package ru.urfu.service.fsm.verify;

import ru.urfu.application.BotResponse;
import ru.urfu.service.fsm.FsmService;
import ru.urfu.service.fsm.StepTransition;
import ru.urfu.service.link.LinkResult;
import ru.urfu.service.link.LinkService;

import java.util.Objects;
import java.util.UUID;

/**
 * Управляет диалогом команды /verify:
 * запрашивает одноразовый код и выполняет привязку новой платформы.
 */
public class VerifyFsmService implements FsmService<VerifySession> {

    private static final String CODE_WAIT = "Для привязки новой платформы введите код";
    private static final String SUCCESS_MESSAGE = "Платформа успешно привязана";
    private static final String CODE_ERROR = "Ошибка неверный код";
    private static final String SELF_LINK_ERROR = "Ошибка: нельзя привязать аккаунт к самому себе";
    private static final String CONFLICT_ERROR = "Ошибка: эта платформа уже привязана к аккаунту";
    private static final String EXITED_MESSAGE = "Вы вышли из режима добавления платформы";

    private final LinkService linkService;
    private final VerifyKeyboardFactory keyboardFactory;

    /**
     * Создаёт сервис диалога привязки платформы.
     *
     * @param linkService     сервис проверки кодов и привязки
     * @param keyboardFactory фабрика клавиатур для диалога
     */
    public VerifyFsmService(LinkService linkService, VerifyKeyboardFactory keyboardFactory) {
        this.linkService = Objects.requireNonNull(linkService, "linkService не может быть null");
        this.keyboardFactory = Objects.requireNonNull(keyboardFactory, "keyboardFactory не может быть null");
    }

    @Override
    public StepTransition start(UUID userId) {
        VerifySession session = new VerifySession(userId);
        return new StepTransition(new BotResponse(CODE_WAIT), session);
    }

    @Override
    public StepTransition handle(VerifySession session, String input) {
        Objects.requireNonNull(session, "session не может быть null");
        String normalized = input == null ? "" : input.trim();

        if (VerifyKeyboardFactory.EXIT_MODE_ACTION.equalsIgnoreCase(normalized)) {
            return new StepTransition(new BotResponse(EXITED_MESSAGE));
        }

        LinkResult result = linkService.verifyCode(session.userId(), normalized);
        return switch (result) {
            case SUCCESS -> new StepTransition(new BotResponse(SUCCESS_MESSAGE));
            case CODE_NOT_FOUND -> continueWithExitButton(CODE_ERROR, session);
            case SELF_LINK -> continueWithExitButton(SELF_LINK_ERROR, session);
            case PLATFORM_CONFLICT -> continueWithExitButton(CONFLICT_ERROR, session);
        };
    }

    private StepTransition continueWithExitButton(String text, VerifySession session) {
        BotResponse response = new BotResponse(text, keyboardFactory.createExitKeyboard());
        return new StepTransition(response, session);
    }
}