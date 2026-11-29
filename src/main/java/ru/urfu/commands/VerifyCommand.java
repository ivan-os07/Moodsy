package ru.urfu.commands;

import ru.urfu.application.BotResponse;
import ru.urfu.service.fsm.DialogType;
import ru.urfu.service.fsm.SessionCoordinator;

import java.util.Objects;
import java.util.UUID;

/**
 * Команда /verify: запускает диалог привязки новой платформы по одноразовому коду.
 */
/*public class VerifyCommand implements BotCommand {

    private static final String ARGS_ERROR =
            "❌ Команда /verify вызывается без параметров.";

    private final SessionCoordinator sessionCoordinator;

    public VerifyCommand(SessionCoordinator sessionCoordinator) {
        this.sessionCoordinator = Objects.requireNonNull(
                sessionCoordinator, "sessionCoordinator не может быть null");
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
        return sessionCoordinator.start(userId, DialogType.VERIFY);
    }
}*/