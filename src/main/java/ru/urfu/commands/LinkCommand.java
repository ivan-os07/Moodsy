package ru.urfu.commands;

import ru.urfu.application.BotResponse;
import ru.urfu.service.link.LinkService;

import java.util.Objects;
import java.util.UUID;

/**
 * Команда /link: генерирует одноразовый код для подключения новой платформы.
 */
public class LinkCommand implements BotCommand {

    private static final String ARGS_ERROR =
            "❌ Команда /link вызывается без параметров.";

    private static final String CODE_MESSAGE_PREFIX =
            "Ваш код для подключения платформы: ";

    private final LinkService linkService;

    public LinkCommand(LinkService linkService) {
        this.linkService = Objects.requireNonNull(linkService, "linkService не может быть null");
    }

    @Override
    public String getCommandKey() {
        return "/link";
    }

    @Override
    public String getDescription() {
        return "Получить код для подключения новой платформы";
    }

    @Override
    public BotResponse execute(UUID userId, String[] args) {
        if (args != null && args.length > 0) {
            return new BotResponse(ARGS_ERROR);
        }
        UUID code = linkService.generateCode(userId);
        return new BotResponse(CODE_MESSAGE_PREFIX + code);
    }
}