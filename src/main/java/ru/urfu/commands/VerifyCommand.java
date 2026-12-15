package ru.urfu.commands;

import ru.urfu.application.BotResponse;
import ru.urfu.service.fsm.DialogType;
import ru.urfu.service.fsm.SessionService;

import java.util.Objects;
import java.util.UUID;

/**
 * Команда /verify: запускает диалог привязки новой платформы по одноразовому коду.
 */
public class VerifyCommand implements BotCommand {
    /**
     * Сообщение об ошибке при передаче с аргументами
     */
    private static final String ARGS_ERROR =
            "❌ Команда /verify вызывается без параметров.";
    /**
     * Координатор диалоговых сессий
     */
    private final SessionService sessionService;

    /**
     * Создает команду привязки новой платформы
     *
     * @param sessionService координатор диалогов
     */
    public VerifyCommand(SessionService sessionService) {
        this.sessionService = Objects.requireNonNull(
                sessionService, "sessionService не может быть null");
    }

    @Override
    public String getCommandKey() {
        return "/verify";
    }

    @Override
    public String getDescription() {
        return "Подключить текущую платформу по коду";
    }

    @Override
    public BotResponse execute(UUID userId, String[] args) {
        if (args != null && args.length > 0) {
            return new BotResponse(ARGS_ERROR);
        }
        return sessionService.handle(userId, "", DialogType.VERIFY);
    }
}